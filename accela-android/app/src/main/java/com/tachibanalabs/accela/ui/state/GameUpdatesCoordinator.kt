package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.CachedSteamApp
import com.tachibanalabs.accela.data.DepotFile
import com.tachibanalabs.accela.data.DepotFiles
import com.tachibanalabs.accela.data.DlcChange
import com.tachibanalabs.accela.data.GameLibraryScanner
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.GameUpdatePolicy
import com.tachibanalabs.accela.data.InstallMetaWriter
import com.tachibanalabs.accela.data.InstalledDlc
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.SteamAppInfoRepository
import com.tachibanalabs.accela.data.SteamDepotSelection
import com.tachibanalabs.accela.data.UpdateDepot
import com.tachibanalabs.accela.data.UpdatePlan
import com.tachibanalabs.accela.data.UpdateSpace
import com.tachibanalabs.accela.data.UpdateZipVerifier
import com.tachibanalabs.accela.data.ZipCheck
import com.tachibanalabs.accela.data.withMeta
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.ports.systems
import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Steam facts for the UI (real sizes, builds) and the game-update flow.
 *
 * Checking is free: one anonymous Steam lookup for the whole Library, cached for a day.
 * Updating costs one Hubcap manifest. The zip is compared with Steam *before* anything is queued,
 * so an outdated manifest never touches the installed game.
 */
class GameUpdatesCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    private val steam: SteamAppInfoRepository,
    private val backend: AccelaBackend,
    private val engine: EngineBridge,
    private val log: (LogLevel, String) -> Unit,
    private val enqueue: (UpdateRequest) -> Unit,
    /** The files of a game changed without a job in the queue. */
    private val onFilesChanged: () -> Unit = {},
    private val freeBytes: (String) -> Long? = { path -> File(path).usableSpace.takeIf { it > 0L } },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** A verified update, ready for the queue. */
    data class UpdateRequest(
        val game: InstalledGame,
        val zip: File,
        val ready: ZipCheck.Ready,
        val fromBuild: String?,
        /** DLC asked for by name, and DLC leaving once the download is done. */
        val added: Set<String> = emptySet(),
        val removed: Set<String> = emptySet(),
        val dlcOnly: Boolean = false,
    )

    private var checkJob: Job? = null
    private var searchJob: Job? = null
    private var updateJob: Job? = null
    private var lastSilentTryMs: Long? = null

    /** DLC changes that were asked for and haven't got to the queue yet, by game: trying again means these. */
    private val wanted = ConcurrentHashMap<String, DlcChange>()

    /** Update whose Cloudflare check the user opened; continues once it is solved. */
    private var awaitingVerification: String? = null

    init {
        scope.launch { steam.restore() }
        scope.launch {
            combine(
                steam.apps,
                state.map { it.library.installed }.distinctUntilChanged(),
                state.map { it.ports.games }.distinctUntilChanged(),
            ) { apps, installed, _ -> apps to installed }.collect { (apps, installed) ->
                state.update { st ->
                    st.copy(
                        updates = st.updates.copy(rows = rows(installed, apps, st.updates)).withLastCheck(),
                        hubcap = st.hubcap.copy(results = st.hubcap.results.map { it.withSteam(apps[it.appId]?.info) }),
                        ports = st.ports.copy(gameBytes = portSizes(st.ports, apps)),
                    )
                }
            }
        }
    }

    /** An Android version may use the Linux or the macOS copy, which has a size of its own. */
    private fun portSizes(ports: PortsUiState, apps: Map<String, CachedSteamApp>): Map<Pair<String, GameSystem>, Long> =
        apps.flatMap { (appId, app) ->
            ports.systems(appId).mapNotNull { system -> app.info?.let { SteamDepotSelection.gameSize(it, system) }?.let { (appId to system) to it.diskBytes } }
        }.toMap()

    fun info(appId: String?) = appId?.let { steam.apps.value[it]?.info }

    // ---- sizes ----------------------------------------------------------------------------------

    /** Real sizes for the results on screen. A newer search replaces one that is still waiting. */
    fun onSearchResults(results: List<HubcapResult>) {
        searchJob?.cancel()
        val ids = results.filter { it.manifestAvailable }.map { it.appId }.take(SEARCH_LOOKUP_LIMIT)
        if (ids.isEmpty()) return
        searchJob = scope.launch { steam.load(ids) }
    }

    /** Loads one app and returns it (cached answer when Steam is unreachable). */
    suspend fun lookup(appId: String) = steam.load(listOf(appId)).let { info(appId) }

    /** Loads many at once, for [info] to answer. */
    suspend fun learn(appIds: List<String>) {
        steam.load(appIds)
    }

    // ---- check ----------------------------------------------------------------------------------

    /** "Check for updates": every installed game with an AppID, in one lookup. */
    fun checkAll() = check(force = true)

    /** Library became visible: refresh quietly when the answers are missing or a day old. */
    fun checkIfStale() {
        val st = state.value
        if (!st.engine.available || st.hasActive || checkJob?.isActive == true) return
        if (installedIds().all(steam::isFresh)) return
        val now = clock()
        if (lastSilentTryMs?.let { now - it in 0 until SILENT_RETRY_MS } == true) return
        lastSilentTryMs = now
        check(force = false)
    }

    private fun installedIds(): List<String> = state.value.library.installed.mapNotNull { it.appId }.distinct()

    private fun check(force: Boolean) {
        if (checkJob?.isActive == true) return
        val ids = installedIds()
        if (ids.isEmpty()) return
        setChecking(checking = true, failed = false)
        checkJob = scope.launch {
            val result = steam.load(ids, force = force)
            result.failure?.let { log(LogLevel.WARN, tr("Couldn't check game versions", "Não consegui verificar as versões") + ": ${EngineCopy.code(it.code)}") }
            setChecking(checking = false, failed = result.failure != null)
            if (result.failure == null) {
                log(LogLevel.OK, tr("Versions checked · ${ids.size} games · ${state.value.updates.availableCount} with an update", "Versões verificadas · ${ids.size} jogos · ${state.value.updates.availableCount} com atualização"))
            }
        }
    }

    private fun setChecking(checking: Boolean, failed: Boolean) {
        state.update { st ->
            val next = st.updates.copy(checking = checking, checkFailed = failed)
            st.copy(updates = next.copy(rows = rows(st.library.installed, steam.apps.value, next)).withLastCheck())
        }
    }

    // ---- update ---------------------------------------------------------------------------------

    /** "Update": fetches the current manifest, verifies it against Steam and queues the job. */
    fun update(path: String) {
        val st = state.value
        if (updateJob?.isActive == true || st.updateJob(path) != null) return
        val row = st.updates.rows.firstOrNull { it.game.path == path } ?: return
        val change = wanted[path]
        val plan = row.version.available
        if (change == null && plan == null) return
        awaitingVerification = null
        prepare(UpdatePreparation(path, removing = change?.remove?.isNotEmpty() == true))
        updateJob = scope.launch {
            try {
                val failure = if (change != null) runDlc(row.game, change) else plan?.let { runUpdate(row.game, it) }
                if (failure == null || !failure.canRetry || failure.updateFirst) wanted -= path
                finishPreparation(path, failure)
            } catch (c: CancellationException) {
                wanted -= path
                finishPreparation(path, null)
                throw c
            } catch (e: HubcapCallException) {
                log(LogLevel.ERROR, tr("Update of ${row.game.name}: ${e.failure.title}", "Atualização de ${row.game.name}: ${e.failure.title}"))
                finishPreparation(path, UpdateFailure(e.failure.title, e.failure.body, e.failure.kind))
            } catch (t: Throwable) {
                log(LogLevel.ERROR, tr("Update of ${row.game.name}", "Atualização de ${row.game.name}") + ": ${EngineCopy.code(t.javaClass.simpleName)}")
                finishPreparation(path, unreadableZip())
            }
        }
    }

    /** Puts DLC into an installed game and takes it out. New DLC brings the pending update along: both are of the same build. */
    fun changeDlc(path: String, change: DlcChange) {
        if (change.isEmpty || updateJob?.isActive == true || state.value.updateJob(path) != null) return
        wanted[path] = change
        update(path)
    }

    /** Stops a fetch that has not reached the queue yet (queued jobs are cancelled from the queue). */
    fun cancelPreparation() {
        updateJob?.cancel()
    }

    fun dismissFailure(path: String) {
        wanted -= path
        state.update { st -> st.copy(updates = st.updates.copy(failures = st.updates.failures - path)) }
    }

    /** The user opened (or left) the Cloudflare check for this update. */
    fun awaitVerification(path: String?) {
        awaitingVerification = path
    }

    /** Cloudflare challenge solved. Returns true when it unblocked an update (now running again). */
    fun resumeAfterVerification(): Boolean {
        val path = awaitingVerification ?: return false
        update(path)
        return true
    }

    private suspend fun runUpdate(game: InstalledGame, plan: UpdatePlan): UpdateFailure? {
        outOfReach(game)?.let { return it }
        // New DLC isn't counted yet: Hubcap may not have it.
        missingSpace(game, plan.only(plan.depots.map { it.id } - plan.newDlc.map { it.id }.toSet()))?.let { return noSpace(it) }
        return withPackage(game, plan) { zip, ready -> queue(game, plan, zip, ready) }
    }

    /** Why nothing can be done to the folder of [game] now. */
    private suspend fun outOfReach(game: InstalledGame): UpdateFailure? {
        if (withContext(Dispatchers.IO) { StoragePaths.isVolumeMissing(game.path) }) {
            return StorageCopy.failure(DestinationIssue.VOLUME_MISSING).let { UpdateFailure(title = it.title, body = it.message) }
        }
        if (!withContext(Dispatchers.IO) { File(game.path).isDirectory }) {
            return UpdateFailure(
                title = tr("The game folder is gone", "A pasta do jogo não existe mais"),
                body = tr("Refresh the Library and download the game again.", "Atualize a Biblioteca e baixe o jogo de novo."),
            )
        }
        return null
    }

    /** Gets a package that brings [plan], the one that is already here when it will do, and goes on with [then]. */
    private suspend fun withPackage(
        game: InstalledGame,
        plan: UpdatePlan,
        /** Enough to not ask Hubcap for another. */
        whole: (ZipCheck.Ready) -> Boolean = { true },
        /** What to say when Hubcap is current and has none of it. Null for an update, whose game is then up to date. */
        without: (() -> UpdateFailure)? = null,
        then: suspend (File, ZipCheck.Ready) -> UpdateFailure?,
    ): UpdateFailure? {
        // A manifest that is already here and current saves one Hubcap request.
        val saved = backend.manifestFile(plan.appId)
        val savedReady = saved?.let { engine.listZip(it) }?.let { UpdateZipVerifier.check(plan, it) as? ZipCheck.Ready }
        if (saved != null && savedReady != null && whole(savedReady)) return then(saved, savedReady)

        val zip = fetch(game, plan.appId) ?: return noKey()
        prepare(UpdatePreparation(game.path, fraction = null, verifying = true))
        val listing = engine.listZip(zip) ?: return unreadableZip()
        return when (val check = UpdateZipVerifier.check(plan, listing)) {
            is ZipCheck.Ready -> then(zip, check)
            ZipCheck.Invalid -> unreadableZip()
            is ZipCheck.WithoutNew -> if (without != null) without() else {
                log(LogLevel.WARN, tr("Hubcap doesn't have the new content of ${game.name}. The rest is already on build ${check.build}.", "O Hubcap não tem o conteúdo novo de ${game.name}. O resto já está no build ${check.build}."))
                withContext(Dispatchers.IO) { InstallMetaWriter.markBuild(File(game.path), check.build) }
                onGameUpdated(game.path)
                UpdateFailure(
                    title = tr("The new content isn't on Hubcap", "O Hubcap não tem o conteúdo novo"),
                    body = tr("The rest of the game is up to date.", "O resto do jogo está atualizado."),
                    canRetry = false,
                )
            }
            is ZipCheck.Behind -> {
                log(LogLevel.WARN, tr("Hubcap is still on build ${check.hubcapBuild ?: "?"}; the latest is ${check.steamBuild ?: "?"}. Nothing was downloaded.", "O Hubcap ainda está no build ${check.hubcapBuild ?: "?"}; o mais recente é o ${check.steamBuild ?: "?"}. Nada foi baixado."))
                hubcapBehind(check)
            }
        }
    }

    /** The current package from Hubcap; null without a key. */
    private suspend fun fetch(game: InstalledGame, appId: String): File? {
        val key = state.value.settings.hubcapApiKey
        if (key.isBlank()) return null
        log(LogLevel.INFO, tr("Getting the zip of ${game.name} · AppID $appId", "Baixando o zip de ${game.name} · AppID $appId"))
        prepare(UpdatePreparation(game.path))
        return backend.hubcapDownload(key, appId) { fraction -> prepare(UpdatePreparation(game.path, fraction)) }
    }

    private suspend fun queue(game: InstalledGame, plan: UpdatePlan, zip: File, ready: ZipCheck.Ready): UpdateFailure? {
        val missing = missingSpace(game, plan.only(ready.depotIds))
        val fits = if (missing == null) ready else {
            // New DLC never keeps a game from being updated: it comes with the next one.
            val dlc = plan.newDlc.map { it.id }.toSet()
            val rest = ready.depotIds.filter { it !in dlc }
            if (rest.isEmpty() || rest.size == ready.depotIds.size || missingSpace(game, plan.only(rest)) != null) return noSpace(missing)
            log(LogLevel.WARN, tr("No room for the new DLC of ${game.name}. Updating the rest.", "Sem espaço para a DLC nova de ${game.name}. Atualizando o resto."))
            ready.copy(depotIds = rest, sizeBytes = plan.only(rest).diskBytes ?: 0L)
        }
        // What was offered and didn't come counts as the person's own choice, so only what was theirs to choose goes in.
        val known = game.availableDepotIds
        val offered = if (known.isEmpty()) fits.availableDepotIds else (known + game.depots.map { it.id } + fits.depotIds).toList()
        enqueue(UpdateRequest(game, zip, fits.copy(availableDepotIds = offered), plan.fromBuild))
        return null
    }

    // ---- DLC of an installed game -----------------------------------------------------------------

    private suspend fun runDlc(installed: InstalledGame, change: DlcChange): UpdateFailure? {
        outOfReach(installed)?.let { return it }
        val appId = installed.appId ?: return null
        // What goes in has to be of the same build as the game: nothing older than now will do.
        steam.load(listOf(appId), force = true)
        val info = info(appId) ?: return UpdateFailure(
            title = tr("Steam didn't answer", "A Steam não respondeu"),
            body = tr("Your game was not changed. Try again in a moment.", "Seu jogo não foi alterado. Tente de novo em instantes."),
        )
        val dlc = InstalledDlc.of(installed, info)
        val gone = dlc.filter { it.installed && it.appId in change.remove }.flatMap { it.depotIds }.toSet()
        val fresh = dlc.filter { !it.installed && it.appId in change.add }.flatMap { it.depotIds }.toSet()
        val update = GameUpdatePolicy.version(installed, steam.apps.value[appId]).available
            ?.depots.orEmpty().filterNot { (it.isNew && it.isDlc) || it.id in gone }

        // All of it was on screen: what is left out now was left out by choice.
        val known = installed.availableDepotIds.ifEmpty { SteamDepotSelection.gameDepots(info, installed.system).map { it.id }.toSet() }
        val offered = (known + installed.depots.map { it.id } + dlc.flatMap { it.depotIds }).toList()

        var game = installed
        var restore = emptySet<String>()
        if (gone.isNotEmpty()) {
            val behind = installed.depots.any { it.manifestId.isNullOrBlank() || info.depot(it.id)?.manifest?.gid != it.manifestId }
            val lists = fileLists(installed, appId, fetch = !behind)
                ?: return if (behind && update.isNotEmpty()) updateFirst() else unknownFiles()
            val folder = File(installed.path)
            val removal = withContext(Dispatchers.IO) { DepotFiles.removal(folder, lists, installed.depots.map { it.id }, gone) } ?: return unknownFiles()
            if (removal.restore.isEmpty()) {
                prepare(UpdatePreparation(installed.path, removing = true))
                val clean = withContext(Dispatchers.IO + NonCancellable) {
                    DepotFiles.delete(folder, removal.delete).also { if (it) InstallMetaWriter.removeDepots(folder, gone, offered, Instant.now().toString()) }
                }
                filesChanged(installed.path)
                if (!clean) {
                    return UpdateFailure(
                        title = tr("Couldn't remove all of it", "Não consegui remover tudo"),
                        body = tr("Some of the DLC's files are still there. Close the game and try again.", "Alguns arquivos da DLC continuam lá. Feche o jogo e tente de novo."),
                    )
                }
                log(LogLevel.OK, tr("DLC removed from ${installed.name}", "DLC removida de ${installed.name}") + " · ${removal.delete.size}")
                game = installed.copy(depots = installed.depots.filterNot { it.id in gone })
            } else {
                // Hubcap only has the game's files of the latest build.
                if (fresh.isEmpty() && update.isNotEmpty()) return updateFirst()
                restore = removal.restore
            }
        }
        val along = if (fresh.isEmpty()) emptyList() else update
        val back = restore.filter { id -> along.none { it.id == id } }.map { id ->
            val manifest = info.depot(id)?.manifest ?: return unknownFiles()
            UpdateDepot(id, manifest.gid, installedGid = null, sizeBytes = manifest.sizeBytes, downloadBytes = manifest.downloadBytes)
        }
        val new = fresh.mapNotNull { info.depot(it) }.map {
            UpdateDepot(it.id, it.manifest?.gid.orEmpty(), installedGid = null, sizeBytes = it.manifest?.sizeBytes, downloadBytes = it.manifest?.downloadBytes, isNew = true, isDlc = true)
        }
        val plan = UpdatePlan(appId, installed.buildId?.takeIf { it.isNotBlank() }, info.buildId, along + back + new)
        if (plan.depots.isEmpty()) return null

        // What only gets its own files back takes no more room than it has.
        val growing = plan.only((along + new).map { it.id })
        if (growing.depots.isNotEmpty()) missingSpace(game, growing)?.let { return noSpace(it) }
        return withPackage(game, plan, whole = { it.depotIds.containsAll(fresh) }, without = { dlcNotThere(all = true) }) { zip, ready ->
            val coming = fresh.filter { it in ready.depotIds }.toSet()
            if (fresh.isNotEmpty() && coming.isEmpty()) return@withPackage dlcNotThere(all = true)
            enqueue(
                UpdateRequest(
                    game, zip, ready.copy(availableDepotIds = offered), plan.fromBuild,
                    added = coming,
                    removed = if (restore.isEmpty()) emptySet() else gone,
                    dlcOnly = along.isEmpty(),
                ),
            )
            dlcNotThere(all = false).takeIf { coming.size < fresh.size }
        }
    }

    /** Which files belong to which depot of [game]: kept with it, or in a package of the same build. */
    private suspend fun fileLists(game: InstalledGame, appId: String, fetch: Boolean): Map<String, List<DepotFile>>? {
        val ids = game.depots.map { it.id }
        var lists = withContext(Dispatchers.IO) { DepotFiles.kept(File(game.path), game.depots) }
        if (lists.keys.containsAll(ids)) return lists
        val saved = backend.manifestFile(appId)
        if (saved != null) lists = lists + withContext(Dispatchers.IO) { DepotFiles.read(saved, game.depots) }
        if (lists.keys.containsAll(ids)) return lists
        if (!fetch) return null
        val zip = fetch(game, appId) ?: return null
        lists = lists + withContext(Dispatchers.IO) { DepotFiles.read(zip, game.depots) }
        return lists.takeIf { it.keys.containsAll(ids) }
    }

    private fun filesChanged(path: String) {
        onGameUpdated(path)
        state.update { it.copy(updates = it.updates.copy(changes = it.updates.changes + 1)) }
        onFilesChanged()
    }

    private fun updateFirst() = UpdateFailure(
        title = tr("Update the game first", "Atualize o jogo primeiro"),
        body = tr("This DLC shares files with the game. It can be removed once the game is up to date.", "Essa DLC divide arquivos com o jogo. Dá para remover assim que o jogo estiver atualizado."),
        updateFirst = true,
    )

    private fun unknownFiles() = if (state.value.settings.hubcapApiKey.isBlank()) noKey() else UpdateFailure(
        title = tr("Can't remove only the DLC", "Não dá para remover só a DLC"),
        body = tr(
            "ACCELA can't tell which files of this copy are the DLC's. Nothing was changed. Download the game again without it instead.",
            "O ACCELA não tem como saber quais arquivos desta cópia são da DLC. Nada foi alterado. Em vez disso, baixe o jogo de novo sem ela.",
        ),
        canRetry = false,
    )

    private fun dlcNotThere(all: Boolean) = UpdateFailure(
        title = if (all) tr("Hubcap doesn't have this DLC", "O Hubcap não tem essa DLC") else tr("Some DLC isn't on Hubcap", "Parte das DLCs não está no Hubcap"),
        body = if (all) tr("Your game was not changed.", "Seu jogo não foi alterado.") else tr("The others were added.", "As outras foram adicionadas."),
        canRetry = false,
    )

    private fun noKey() = UpdateFailure(
        title = tr("No Hubcap key", "Sem chave do Hubcap"),
        body = tr("Add your key in Settings to download.", "Adicione sua chave em Ajustes para baixar."),
        kind = HubcapErrorKind.MISSING_KEY,
    )

    private suspend fun missingSpace(game: InstalledGame, plan: UpdatePlan): Long? =
        withContext(Dispatchers.IO) { UpdateSpace.missing(plan, game, freeBytes(game.path)) }

    private fun noSpace(missing: Long) = UpdateFailure(
        title = tr("Not enough space", "Espaço insuficiente"),
        body = tr("Free up ${formatBytes(missing)} to update safely.", "Libere ${formatBytes(missing)} para atualizar com segurança."),
    )

    private fun hubcapBehind(check: ZipCheck.Behind): UpdateFailure {
        val older = (GameUpdatePolicy.compareBuilds(check.hubcapBuild, check.steamBuild) ?: 0) < 0
        return UpdateFailure(
            title = tr("Hubcap doesn't have it yet", "O Hubcap ainda não tem"),
            body = if (older) {
                tr(
                    "Hubcap is still on build ${check.hubcapBuild}; the latest is ${check.steamBuild}. Your game was not changed. Try again later.",
                    "O Hubcap ainda está no build ${check.hubcapBuild}; o mais recente é o ${check.steamBuild}. Seu jogo não foi alterado. Tente mais tarde.",
                )
            } else {
                tr(
                    "Hubcap's manifest does not have the new files yet. Your game was not changed. Try again later.",
                    "O manifest do Hubcap ainda não traz os arquivos novos. Seu jogo não foi alterado. Tente mais tarde.",
                )
            },
        )
    }

    private fun unreadableZip() = UpdateFailure(
        title = tr("Couldn't prepare the update", "Não consegui preparar a atualização"),
        body = tr("Your game was not changed. Try again in a moment.", "Seu jogo não foi alterado. Tente de novo em instantes."),
    )

    private fun prepare(value: UpdatePreparation) = state.update { st ->
        st.copy(updates = st.updates.copy(preparing = value, failures = st.updates.failures - value.path))
    }

    private fun finishPreparation(path: String, failure: UpdateFailure?) = state.update { st ->
        val failures = st.updates.failures - path
        st.copy(updates = st.updates.copy(preparing = null, failures = if (failure == null) failures else failures + (path to failure)))
    }

    /**
     * An update just finished: re-read that game's meta right away, so it stops showing as outdated
     * while the full Library scan (which measures every folder) is still running.
     */
    fun onGameUpdated(path: String) {
        scope.launch {
            val meta = withContext(Dispatchers.IO) { GameLibraryScanner.readMeta(File(path)) } ?: return@launch
            state.update { st ->
                val installed = st.library.installed.map { g -> if (g.path == path) g.withMeta(meta) else g }
                st.copy(library = st.library.copy(installed = installed))
            }
        }
    }

    // ---- derived state --------------------------------------------------------------------------

    private fun rows(installed: List<InstalledGame>, apps: Map<String, CachedSteamApp>, ui: UpdatesUiState): List<GameUpdateRow> =
        GameUpdatePolicy.sorted(
            installed.map { game ->
                game to GameUpdatePolicy.version(game, game.appId?.let(apps::get), ui.checking, ui.checkFailed)
            },
        ).map { (game, version) -> GameUpdateRow(game, version, InstalledDlc.of(game, game.appId?.let { apps[it]?.info })) }

    private fun UpdatesUiState.withLastCheck() = copy(lastCheckedAtMs = rows.mapNotNull { it.version.checkedAtMs }.maxOrNull())

    private companion object {
        const val SEARCH_LOOKUP_LIMIT = 80
        const val SILENT_RETRY_MS = 15L * 60 * 1000
    }
}
