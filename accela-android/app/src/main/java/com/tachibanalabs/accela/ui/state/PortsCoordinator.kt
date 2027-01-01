package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.InstallMetaWriter
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.ports.PortCatalog
import com.tachibanalabs.accela.data.ports.PortCatalogRepository
import com.tachibanalabs.accela.data.ports.PortFiles
import com.tachibanalabs.accela.data.ports.PortFilesMissingException
import com.tachibanalabs.accela.data.ports.PortHandover
import com.tachibanalabs.accela.data.ports.PortReleases
import com.tachibanalabs.accela.data.ports.PortSpaceException
import com.tachibanalabs.accela.data.ports.PortStore
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.data.update.ApkCheck
import com.tachibanalabs.accela.data.update.ApkIdentity
import com.tachibanalabs.accela.data.update.AppUpdateException
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.ports.PortArtwork
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Android side of the Android versions (a fake in tests). The ones that read block. */
interface PortPlatform {
    /** Null when the app isn't installed. */
    fun installed(packageName: String): ApkIdentity?

    /** Size of the installed APK, which tells one build from another. */
    fun installedSize(packageName: String): Long?

    fun read(apk: File): ApkIdentity?

    fun canInstall(): Boolean

    fun openInstallPermission(): Boolean

    suspend fun install(apk: File, packageName: String): InstallOutcome

    /** Android asks before removing it. */
    fun remove(packageName: String): Boolean

    fun open(packageName: String): Boolean

    fun openPage(url: String): Boolean

    /** The file picker has to look at what ACCELA offers again. */
    fun filesChanged()
}

/**
 * Android versions of the games: the list, what is on the device, and everything between "Download" and
 * "Open" that isn't the game's own download. That one goes through the same queue as any other.
 */
class PortsCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    private val catalog: PortCatalogRepository,
    private val platform: PortPlatform,
    private val store: PortStore,
    private val releases: PortReleases,
    private val apkDir: File,
    private val storageRoot: File,
    /** Streams an address into a file and returns its SHA-256. */
    private val download: suspend (url: String, target: File, size: Long, onProgress: (Float) -> Unit) -> String,
    /** The game at this folder changed on disk. */
    private val reread: (path: String) -> Unit,
    private val log: (LogLevel, String) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val jobs = HashMap<PortKey, Job>()
    private var installing: Job? = null
    private var refreshing: Job? = null

    /** The person went to Android's settings to allow installs; this one goes on when they are back. */
    private var awaitingPermission: PortKey? = null
    private var list = PortCatalog()

    private val _confirmed = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Games whose version was just chosen and still need their files: the page goes on with the download. */
    val confirmed: SharedFlow<String> = _confirmed.asSharedFlow()

    private val ports get() = state.value.ports

    init {
        scope.launch {
            show(catalog.known())
            look()
            askLists()
            askProjects()
        }
        scope.launch {
            state.map { it.stageDisplay != null }.distinctUntilChanged().collect { two -> update { it.copy(twoScreens = two) } }
        }
        scope.launch {
            state.map { it.library.installed to it.ports.installed }.distinctUntilChanged().collect { (games, _) ->
                // Nothing listed also means "not looked at yet"; files that are gone are skipped anyway.
                if (games.isNotEmpty()) offerFiles(games)
            }
        }
    }

    /** The app counts the time by itself: nothing is asked when the lists are recent. */
    private suspend fun askLists() = catalog.newer()?.let { show(it) }

    private suspend fun show(next: PortCatalog) {
        list = next
        PortArtwork.know(next.games.values)
        val known = withContext(io) { store.releases() }
        update { it.copy(games = PortReleases.apply(next, known).games) }
        look()
    }

    /** Whether the apps ACCELA installed have newer ones, asked where they are made. */
    private suspend fun askProjects() {
        val ours = withContext(io) { store.installedSizes() }
        ask(ports.games.values.flatMap { it.versions }.filter { it.packageName in ours && ports.has(it) })
    }

    private suspend fun ask(versions: List<PortVersion>) {
        if (versions.isNotEmpty() && releases.look(versions)) show(list)
    }

    // ---- what is on the device ------------------------------------------------------------------

    /** ACCELA was opened again: apps and files may have changed, and there may be newer lists. */
    fun refresh() {
        if (refreshing?.isActive != true) refreshing = scope.launch {
            look()
            askLists()
            askProjects()
        }
        awaitingPermission?.let { key ->
            awaitingPermission = null
            if (platform.canInstall()) find(key)?.let { install(key.appId, it) }
        }
    }

    private suspend fun look() {
        val versions = ports.games.values.flatMap { it.versions }
        val seen = withContext(io) {
            val ours = store.installedSizes()
            val from = store.sources()
            val published = versions.groupBy({ it.packageName }, { it.apk })
            val installed = published.keys.mapNotNull { name ->
                val identity = platform.installed(name) ?: return@mapNotNull null
                val size = platform.installedSize(name)
                // Only an app ACCELA put there: one updated elsewhere isn't its business.
                val old = published.getValue(name).none { apk -> from[name]?.let { it == apk.url } ?: (apk.size == size) }
                name to InstalledPort(identity.signers, outdated = size != null && size == ours[name] && old)
            }.toMap()
            val placed = versions.filter { v ->
                v.take?.how == PortHandover.PLACE && v.packageName in installed && PortFiles.hasFiles(File(storageRoot, v.take.to.orEmpty()))
            }.map { it.repo }.toSet()
            val fetched = versions.map { it.apk }.filter { apkFile(it.url).length() == it.size }.map { it.url }.toSet()
            Triple(installed, placed, fetched)
        }
        update { it.copy(installed = seen.first, placed = seen.second, fetched = seen.third) }
    }

    /** Puts the files the installed versions ask for one tap away, in Android's picker. */
    private suspend fun offerFiles(games: List<InstalledGame>) = withContext(io) {
        val files = games.flatMap { copy ->
            ports.game(copy.appId)?.versions.orEmpty()
                .filter { it.take != null && it.system == copy.system && (it.repo == copy.port || ports.has(it)) }
                .mapNotNull { v -> PortFiles.fileFor(File(copy.path), v.take!!)?.path }
        }.distinct()
        if (store.offer(files)) platform.filesChanged()
    }

    // ---- choosing -------------------------------------------------------------------------------

    /** The pages follow Search again, also the one switched by hand on the second screen. */
    fun setSearchAndroid(android: Boolean) = update { it.copy(searchAndroid = android, sides = emptyMap()) }

    fun setSide(appId: String, android: Boolean) = update { it.copy(sides = it.sides + (appId to android)) }

    /** A page that is closed forgets the side it was on: the next one starts where Search is. */
    fun leave(appId: String) = update { it.copy(sides = it.sides - appId) }

    fun choose(appId: String) {
        update { it.copy(sheet = appId) }
        // What is about to be downloaded is the newest there is, however old the list.
        scope.launch { ask(ports.game(appId)?.versions.orEmpty()) }
    }

    fun closeSheet() = update { it.copy(sheet = null) }

    fun pick(appId: String, version: PortVersion) = update { it.copy(picked = it.picked + (appId to version.repo)) }

    /** "Choose a version" was answered. */
    fun confirm(appId: String, version: PortVersion) {
        pick(appId, version)
        closeSheet()
        val step = ports.step(appId, version, state.value.library)
        if (step is PortStep.Get && step.content) _confirmed.tryEmit(appId) else act(appId)
    }

    /** Opens the copy of a game with the version it is for, or does what is missing for that. */
    fun play(appId: String, version: PortVersion): PortStep {
        pick(appId, version)
        return ports.step(appId, version, state.value.library).also { act(appId) }
    }

    // ---- download -------------------------------------------------------------------------------

    /** What the game's own download has to know when its page is on the Android side. */
    fun request(appId: String): Pair<GameSystem, JobPort>? {
        val version = ports.version(appId, state.value.library) ?: return null
        return version.system to JobPort(version.repo, version.name, version.clean)
    }

    /** The game's files are on their way: the app comes along, so both end about the same time. */
    fun fetchAhead(appId: String) {
        val version = ports.version(appId, state.value.library) ?: return
        if (!ports.has(version)) work(appId, version) { fetch(it, version) }
    }

    /** The job of an Android version ended well and the Library already lists its files. */
    fun onContentReady(job: QueueJob) {
        val appId = job.appId ?: return
        val version = job.port?.let { find(PortKey(appId, it.repo)) } ?: return
        update { it.copy(picked = it.picked + (appId to version.repo)) }
        val key = PortKey(appId, version.repo)
        val fetching = jobs[key]
        scope.launch {
            // The app may still be coming; its own failure doesn't stop the files.
            fetching?.join()
            work(appId, version) { complete(it, version) }
        }
    }

    /** The main button, for everything that isn't the game's own download. */
    fun act(appId: String) {
        val version = ports.version(appId, state.value.library) ?: return
        when (ports.step(appId, version, state.value.library)) {
            is PortStep.Get -> work(appId, version) {
                complete(it, version)
                if (!ports.has(version) && !ports.isBlocked(version)) install(appId, version)
            }
            is PortStep.Working -> Unit
            PortStep.Install -> install(appId, version)
            PortStep.Replace -> platform.remove(version.packageName)
            PortStep.Open -> open(appId, version)
        }
    }

    /** A newer app for a version that is already installed. */
    fun updateApp(appId: String) {
        val version = ports.version(appId, state.value.library) ?: return
        work(appId, version) {
            fetch(it, version)
            install(appId, version)
        }
    }

    fun cancel(appId: String, version: PortVersion) {
        jobs[PortKey(appId, version.repo)]?.cancel()
    }

    fun openPage(version: PortVersion) = platform.openPage(version.page)

    fun dismissFailure(appId: String) = update { p -> p.copy(failures = p.failures.filterKeys { it.appId != appId }) }

    private fun open(appId: String, version: PortVersion) {
        val copy = PortsUiState.content(appId, version, state.value.library)
        val take = version.take
        scope.launch {
            // Files ACCELA made can be deleted by whoever is short of space: make them again first.
            if (copy != null && take != null && !withContext(io) { PortFiles.isInPlace(File(copy.path), storageRoot, take) }) {
                work(appId, version) { complete(it, version, again = true) }
                return@launch
            }
            if (!platform.open(version.packageName)) fail(PortKey(appId, version.repo), PortFailures.notOpened(version))
        }
    }

    private suspend fun complete(key: PortKey, version: PortVersion, again: Boolean = false) {
        if (!ports.has(version)) fetch(key, version)
        val copy = PortsUiState.content(key.appId, version, state.value.library) ?: return
        if (again || !PortsUiState.isPrepared(version, copy)) prepare(key, version, copy)
        offerFiles(state.value.library.installed)
    }

    private suspend fun fetch(key: PortKey, version: PortVersion) {
        val target = apkFile(version.apk.url)
        if (withContext(io) { target.length() } == version.apk.size) return
        progress(key, PortStage.FETCHING, null)
        withContext(io) {
            apkDir.mkdirs()
            val missing = version.apk.size * 2 - apkDir.usableSpace
            if (missing > 0) throw PortSpaceException(missing)
            val part = File(target.path + ".part")
            try {
                val sha = download(version.apk.url, part, version.apk.size) { progress(key, PortStage.FETCHING, it) }
                verify(part, sha, version)?.let { throw AppUpdateException(it, "Not the published app") }
                if (!part.renameTo(target)) throw IOException("Cannot save ${target.path}")
            } finally {
                part.delete()
            }
        }
        update { it.copy(fetched = it.fetched + version.apk.url) }
    }

    private fun verify(apk: File, sha256: String, version: PortVersion): AppUpdateFailure? {
        val expected = version.apk.sha256
        if (expected != null && !expected.equals(sha256, ignoreCase = true)) return AppUpdateFailure.HASH
        val identity = platform.read(apk)
        return when {
            identity == null || identity.packageName != version.packageName -> AppUpdateFailure.HASH
            version.signer !in identity.signers -> AppUpdateFailure.HASH
            else -> null
        }
    }

    private suspend fun prepare(key: PortKey, version: PortVersion, copy: InstalledGame) {
        val take = version.take ?: return
        progress(key, PortStage.PREPARING, null)
        withContext(io) {
            PortFiles.prepare(File(copy.path), storageRoot, take, active = { isActive }) { progress(key, PortStage.PREPARING, it) }
            InstallMetaWriter.markPrepared(File(copy.path), version.repo)
        }
        update { it.copy(placed = if (take.how == PortHandover.PLACE) it.placed + version.repo else it.placed) }
        // The step on screen comes from here: it can't wait for the re-read.
        state.update { st ->
            st.copy(library = st.library.copy(installed = st.library.installed.map { g ->
                if (g.path == copy.path) g.copy(prepared = g.prepared + (version.repo to g.buildId.orEmpty())) else g
            }))
        }
        reread(copy.path)
    }

    private fun install(appId: String, version: PortVersion) {
        val key = PortKey(appId, version.repo)
        if (!platform.canInstall()) {
            awaitingPermission = key
            if (!platform.openInstallPermission()) fail(key, PortFailures.of(AppUpdateFailure.PERMISSION, version))
            return
        }
        update { it.copy(failures = it.failures - key) }
        installing?.cancel()
        installing = scope.launch {
            val apk = apkFile(version.apk.url)
            when (val outcome = platform.install(apk, version.packageName)) {
                InstallOutcome.Success -> {
                    withContext(io) {
                        platform.installedSize(version.packageName)?.let { store.installed(version.packageName, it, version.apk.url) }
                        apk.delete()
                    }
                    log(LogLevel.OK, "${version.name} ${version.version}")
                    look()
                }
                InstallOutcome.Dismissed -> look()
                is InstallOutcome.Failed -> fail(key, PortFailures.of(outcome.kind, version))
            }
        }
    }

    // ---- bookkeeping ----------------------------------------------------------------------------

    private fun work(appId: String, version: PortVersion, block: suspend (PortKey) -> Unit) {
        val key = PortKey(appId, version.repo)
        if (jobs[key]?.isActive == true) return
        update { it.copy(failures = it.failures - key, work = it.work + (key to PortWork(PortStage.FETCHING))) }
        jobs[key] = scope.launch {
            try {
                block(key)
            } catch (c: CancellationException) {
                throw c
            } catch (e: PortSpaceException) {
                fail(key, PortFailures.space(e.missing))
            } catch (e: PortFilesMissingException) {
                log(LogLevel.WARN, "${version.name}: ${e.message}")
                fail(key, PortFailures.missingFiles())
            } catch (e: AppUpdateException) {
                fail(key, PortFailures.of(e.kind, version))
            } catch (e: IOException) {
                log(LogLevel.WARN, "${version.name}: ${e.message}")
                fail(key, PortFailures.unknown())
            } finally {
                update { it.copy(work = it.work - key) }
            }
        }
    }

    private fun progress(key: PortKey, stage: PortStage, fraction: Float?) {
        // Whole percents: nothing on screen shows more, and a fast disk would redraw it for every block.
        val next = PortWork(stage, fraction?.let { (it * 100).toInt() / 100f })
        if (ports.work[key] != next) update { if (key in it.work) it.copy(work = it.work + (key to next)) else it }
    }

    private fun fail(key: PortKey, failure: PortFailure) = update { it.copy(failures = it.failures + (key to failure)) }

    private fun find(key: PortKey): PortVersion? = ports.game(key.appId)?.versions?.firstOrNull { it.repo == key.repo }

    private fun apkFile(url: String): File = File(apkDir, "${ApkCheck.fingerprint(url.toByteArray()).take(16)}.apk")

    private fun update(change: (PortsUiState) -> PortsUiState) = state.update { it.copy(ports = change(it.ports)) }
}

/** What went wrong, in words the person can act on. */
internal object PortFailures {
    fun of(kind: AppUpdateFailure, version: PortVersion): PortFailure = when (kind) {
        AppUpdateFailure.OFFLINE -> PortFailure(
            Phrase("No connection", "Sem conexão"),
            Phrase("Check your internet and try again.", "Verifique sua internet e tente de novo."),
        )
        AppUpdateFailure.SERVER -> PortFailure(
            Phrase("Couldn't get the app", "Não consegui baixar o app"),
            Phrase("The page of ${version.name} didn't send it. Try again later.", "A página de ${version.name} não enviou. Tente mais tarde."),
        )
        AppUpdateFailure.HASH -> PortFailure(
            Phrase("This isn't the app that was checked", "Este não é o app que foi conferido"),
            Phrase("The file changed on its page, so ACCELA didn't install it. Try again tomorrow.", "O arquivo mudou na página dele, então o ACCELA não instalou. Tente de novo amanhã."),
        )
        AppUpdateFailure.SIGNATURE -> PortFailure(
            Phrase("Another build is already installed", "Outra versão já está instalada"),
            Phrase("Android keeps only one ${version.name}. Remove the one you have and try again.", "O Android só aceita um ${version.name}. Remova o que você tem e tente de novo."),
        )
        AppUpdateFailure.PERMISSION -> PortFailure(
            Phrase("Android needs your permission", "O Android precisa da sua permissão"),
            Phrase("In Android's settings, allow ACCELA to install apps.", "Nas configurações do Android, permita que o ACCELA instale apps."),
        )
        AppUpdateFailure.SPACE -> PortFailure(
            Phrase("Not enough space", "Espaço insuficiente"),
            Phrase("Free up some space and try again.", "Libere espaço e tente de novo."),
        )
        AppUpdateFailure.INSTALL -> PortFailure(
            Phrase("Android didn't install it", "O Android não instalou"),
            Phrase("Try again. If your device blocks it, allow installs from ACCELA in its settings.", "Tente de novo. Se o aparelho bloquear, permita instalações do ACCELA nas configurações dele."),
        )
    }

    fun space(missing: Long) = formatBytes(missing).let {
        PortFailure(Phrase("Not enough space", "Espaço insuficiente"), Phrase("Free up $it and try again.", "Libere $it e tente de novo."))
    }

    fun missingFiles() = PortFailure(
        Phrase("A file is missing from the game", "Falta um arquivo no jogo"),
        Phrase("Download the game again and it comes back.", "Baixe o jogo de novo e ele volta."),
    )

    fun notOpened(version: PortVersion) = PortFailure(
        Phrase("Couldn't open ${version.name}", "Não consegui abrir ${version.name}"),
        Phrase("Open it from your app list.", "Abra pela sua lista de apps."),
    )

    fun unknown() = PortFailure(
        Phrase("Couldn't get the files ready", "Não consegui preparar os arquivos"),
        Phrase("Try again. Nothing was lost.", "Tente de novo. Nada foi perdido."),
    )
}
