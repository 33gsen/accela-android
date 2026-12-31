package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.CachedSteamApp
import com.tachibanalabs.accela.data.GameLibraryScanner
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.GameUpdatePolicy
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.SteamAppInfoRepository
import com.tachibanalabs.accela.data.SteamDepotSelection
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    private val freeBytes: (String) -> Long? = { path -> File(path).usableSpace.takeIf { it > 0L } },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** A verified update, ready for the queue. */
    data class UpdateRequest(
        val game: InstalledGame,
        val zip: File,
        val ready: ZipCheck.Ready,
        val fromBuild: String?,
    )

    private var checkJob: Job? = null
    private var searchJob: Job? = null
    private var updateJob: Job? = null
    private var lastSilentTryMs: Long? = null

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
        val plan = row.version.available ?: return
        awaitingVerification = null
        prepare(UpdatePreparation(path))
        updateJob = scope.launch {
            try {
                val failure = runUpdate(row.game, plan)
                finishPreparation(path, failure)
            } catch (c: CancellationException) {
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

    /** Stops a fetch that has not reached the queue yet (queued jobs are cancelled from the queue). */
    fun cancelPreparation() {
        updateJob?.cancel()
    }

    fun dismissFailure(path: String) {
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
        if (withContext(Dispatchers.IO) { StoragePaths.isVolumeMissing(game.path) }) {
            return StorageCopy.failure(DestinationIssue.VOLUME_MISSING).let { UpdateFailure(title = it.title, body = it.message) }
        }
        if (!withContext(Dispatchers.IO) { File(game.path).isDirectory }) {
            return UpdateFailure(
                title = tr("The game folder is gone", "A pasta do jogo não existe mais"),
                body = tr("Refresh the Library and download the game again.", "Atualize a Biblioteca e baixe o jogo de novo."),
            )
        }
        val missing = withContext(Dispatchers.IO) { UpdateSpace.missing(plan, game, freeBytes(game.path)) }
        if (missing != null) {
            return UpdateFailure(
                title = tr("Not enough space", "Espaço insuficiente"),
                body = tr("Free up ${formatBytes(missing)} to update safely.", "Libere ${formatBytes(missing)} para atualizar com segurança."),
            )
        }

        // A manifest that is already here and current saves one Hubcap request.
        val saved = backend.manifestFile(plan.appId)
        val savedReady = saved?.let { engine.listZip(it) }?.let { UpdateZipVerifier.check(plan, it) as? ZipCheck.Ready }
        if (saved != null && savedReady != null) return queue(game, plan, saved, savedReady)

        val key = state.value.settings.hubcapApiKey
        if (key.isBlank()) {
            return UpdateFailure(
                title = tr("No Hubcap key", "Sem chave do Hubcap"),
                body = tr("Add your key in Settings to download.", "Adicione sua chave em Ajustes para baixar."),
                kind = HubcapErrorKind.MISSING_KEY,
            )
        }
        log(LogLevel.INFO, tr("Getting the zip to update ${game.name} · AppID ${plan.appId}", "Baixando o zip para atualizar ${game.name} · AppID ${plan.appId}"))
        val zip = backend.hubcapDownload(key, plan.appId) { fraction ->
            prepare(UpdatePreparation(game.path, fraction))
        }
        prepare(UpdatePreparation(game.path, fraction = null, verifying = true))
        val listing = engine.listZip(zip) ?: return unreadableZip()
        return when (val check = UpdateZipVerifier.check(plan, listing)) {
            is ZipCheck.Ready -> queue(game, plan, zip, check)
            ZipCheck.Invalid -> unreadableZip()
            is ZipCheck.Behind -> {
                log(LogLevel.WARN, tr("Hubcap is still on build ${check.hubcapBuild ?: "?"}; the latest is ${check.steamBuild ?: "?"}. Nothing was downloaded.", "O Hubcap ainda está no build ${check.hubcapBuild ?: "?"}; o mais recente é o ${check.steamBuild ?: "?"}. Nada foi baixado."))
                hubcapBehind(check)
            }
        }
    }

    private fun queue(game: InstalledGame, plan: UpdatePlan, zip: File, ready: ZipCheck.Ready): UpdateFailure? {
        enqueue(UpdateRequest(game, zip, ready, plan.fromBuild))
        return null
    }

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
        ).map { (game, version) -> GameUpdateRow(game, version) }

    private fun UpdatesUiState.withLastCheck() = copy(lastCheckedAtMs = rows.mapNotNull { it.version.checkedAtMs }.maxOrNull())

    private companion object {
        const val SEARCH_LOOKUP_LIMIT = 80
        const val SILENT_RETRY_MS = 15L * 60 * 1000
    }
}
