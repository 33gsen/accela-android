package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.ports.portFor
import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.tachibanalabs.accela.BuildConfig
import com.tachibanalabs.accela.data.AndroidGameNativeLauncher
import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.DepotFiles
import com.tachibanalabs.accela.data.GameItem
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.PublishedFile
import com.tachibanalabs.accela.data.ZipAppId
import com.tachibanalabs.accela.data.ports.PortCatalogRepository
import com.tachibanalabs.accela.data.ports.PortReleases
import com.tachibanalabs.accela.data.ports.PortStore
import com.tachibanalabs.accela.data.protection.ProtectionRepository
import com.tachibanalabs.accela.data.protection.SteamStorePages
import com.tachibanalabs.accela.data.GameNativeLauncher
import com.tachibanalabs.accela.data.runner.AndroidGameRunners
import com.tachibanalabs.accela.data.SteamAppInfoRepository
import com.tachibanalabs.accela.data.SteamStoreRepository
import com.tachibanalabs.accela.data.discover.DiscoverRepository
import com.tachibanalabs.accela.data.community.CommunityCache
import com.tachibanalabs.accela.data.community.CommunityRepository
import com.tachibanalabs.accela.data.community.EmuReadyApi
import com.tachibanalabs.accela.data.update.AppUpdateRepository
import com.tachibanalabs.accela.data.update.GitHubReleases
import com.tachibanalabs.accela.data.update.UpdateHttp
import com.tachibanalabs.accela.service.AndroidAppUpdatePlatform
import com.tachibanalabs.accela.service.AndroidPortPlatform
import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.StageDisplayInfo
import com.tachibanalabs.accela.ui.stage.StageDisplays
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.ThemeMode
import com.tachibanalabs.accela.service.AccelaDownloads
import com.tachibanalabs.accela.service.DownloadControl
import com.tachibanalabs.accela.service.ProgressNotice
import com.tachibanalabs.accela.service.ProgressNoticeGate
import com.tachibanalabs.accela.util.StoragePaths
import com.tachibanalabs.accela.util.StorageProbe
import com.tachibanalabs.accela.util.StorageVolumes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Mounting a card reports several states in a row; only the last one matters. */
private const val VOLUME_SETTLE_MS = 600L

/**
 * Single source of truth for the ACCELA UI (DESIGN_SPEC §16.3): queue, processing progress,
 * log console, Hubcap state, settings, library/engine/device summaries and the last finished job.
 * Shared by the phone UI ([com.tachibanalabs.accela.ui.AccelaApp]) and (via mapping) the Palco.
 *
 * Seams for the rest of the team:
 *  - [backend] (`AccelaBackend`): settings + Hubcap + library + recent zip. Swap `FakeAccelaBackend`
 *    for the data-layer adapter when `data/` lands.
 *  - [engine] (`EngineBridge`): the embedded engine bridge. Swap `FakeEngineBridge` for the real
 *    bridge when `engine/INTEGRATION.md` lands; the UI already consumes phases/progress/logs.
 */
@OptIn(FlowPreview::class)
class AppController(
    app: Application,
    val backend: AccelaBackend = FakeAccelaBackend(app),
    val engine: EngineBridge = FakeEngineBridge(),
) : AndroidViewModel(app) {

    private val appContext: Application get() = getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    /** Console lines, apart from [state]: a chatty engine must not redraw the screens around it. */
    private val logBuffer = LogBuffer(scope)
    val logs: StateFlow<List<LogLine>> = logBuffer.lines

    /** Main thread only, like everything that starts or ends a job. */

    private val progressNotices = ProgressNoticeGate(clock = SystemClock::elapsedRealtime)

    private var logSeq = 0L
    private var jobSeq = 0L
    private var runJob: Job? = null
    private var searchJob: Job? = null
    private var demoApplied = false
    private var searchSeq = 0

    /** Real sizes, versions and updates (Steam public info through the engine). */
    val updates: GameUpdatesCoordinator = GameUpdatesCoordinator(
        scope = scope,
        state = _state,
        steam = SteamAppInfoRepository(
            cacheFile = File(appContext.filesDir, "steam_app_info.json"),
            source = { ids -> engine.appInfo(ids) },
        ),
        backend = backend,
        engine = engine,
        log = { level, message -> appendLog("core.update", level, message) },
        enqueue = ::enqueueUpdate,
        onFilesChanged = { scope.launch { refreshStorage() } },
    )

    private val gameNative: GameNativeLauncher = AndroidGameNativeLauncher(appContext)

    /** Library folders of a Steam AppID (the same game can be there twice). */
    private fun installedGames(appId: String): List<GameItem> =
        _state.value.library.installed.filter { it.appId == appId }.map { GameItem(path = it.path, name = it.name, appId = it.appId) }

    private val emuReady = CommunityRepository(
        api = EmuReadyApi(BuildConfig.VERSION_NAME),
        cache = CommunityCache(File(appContext.filesDir, "community")),
        scope = scope,
        allowed = { backend.settings.value.communityEnabled },
    )

    /** What Home suggests: Steam's games of the moment that run on this device. */
    val discover: DiscoverCoordinator = DiscoverCoordinator(
        scope = scope,
        state = _state,
        settings = backend.settings,
        savedSettings = backend::savedSettings,
        games = DiscoverRepository(File(appContext.filesDir, "discover.json"), SteamStoreRepository::popular),
        community = emuReady,
        identity = { CommunityPlatform.identity(appContext) },
        everything = SteamStoreRepository::everything,
    )

    /** A game of Home's shelves as the game page wants it. Its size arrives with [GameUpdatesCoordinator.lookup]. */
    fun suggested(appId: String): HubcapResult? = discover.result(appId, updates::info)

    /** How games run for other people (EmuReady, read-only), loaded for the game on screen. */
    val community: CommunityCoordinator = CommunityCoordinator(
        scope = scope,
        state = _state,
        settings = backend.settings,
        savedSettings = backend::savedSettings,
        repository = emuReady,
        identity = { CommunityPlatform.identity(appContext) },
        installedRunners = { CommunityPlatform.installedRunners(appContext) },
        showLink = { CommunityPlatform.openLink(appContext, it) },
        launchBlock = { appId ->
            val blocks = installedGames(appId).map(gameNative::configBlock)
            when {
                blocks.isEmpty() -> ConfigLaunchBlock.NOT_IN_LIBRARY
                null in blocks -> null
                else -> blocks.first()
            }
        },
        launchConfig = { appId, config ->
            val games = installedGames(appId)
            (games.firstOrNull { gameNative.configBlock(it) == null } ?: games.firstOrNull())
                ?.let { gameNative.offerConfig(it, config) } ?: ConfigLaunchResult.Failed
        },
    )

    /** Opens games in whichever runners are installed. */
    val runners: RunnerCoordinator = RunnerCoordinator(scope, _state, AndroidGameRunners(appContext, gameNative))

    private val github = UpdateHttp(BuildConfig.VERSION_NAME)

    private val portStore = PortStore.of(appContext.filesDir)

    private fun published(saved: String, asset: String, url: String, maxBytes: Long) = PublishedFile(
        saved = File(appContext.filesDir, saved),
        bundled = { appContext.assets.open(asset).bufferedReader().use { it.readText() } },
        published = { runCatching { github.text(url, maxBytes) }.getOrNull() },
    )

    /** Versions of the games made for Android. */
    val ports: PortsCoordinator = PortsCoordinator(
        scope = scope,
        state = _state,
        catalog = PortCatalogRepository(
            listOf(
                published("android_versions.json", PortCatalogRepository.STEAM_ASSET, PortCatalogRepository.STEAM_URL, PortCatalogRepository.MAX_BYTES),
                published("android_versions_others.json", PortCatalogRepository.OTHERS_ASSET, PortCatalogRepository.OTHERS_URL, PortCatalogRepository.MAX_BYTES),
            ),
        ),
        platform = AndroidPortPlatform(appContext),
        store = portStore,
        releases = PortReleases(portStore, ask = { github.text(it) }),
        apkDir = File(appContext.cacheDir, "ports"),
        storageRoot = StoragePaths.primaryExternal(),
        download = { url, target, size, onProgress ->
            github.download(url, target, size) { done, total -> if (total != null) onProgress(done.toFloat() / total) }
        },
        reread = { updates.onGameUpdated(it) },
        log = { level, message -> appendLog("core.android", level, message) },
    )

    /** Which games have Denuvo or an anti-cheat, and the warning before they are downloaded. */
    val protection: ProtectionCoordinator = ProtectionCoordinator(
        scope = scope,
        state = _state,
        repository = ProtectionRepository(
            file = published("protected_games.json", ProtectionRepository.ASSET, ProtectionRepository.URL, ProtectionRepository.MAX_BYTES),
            steam = SteamStorePages(BuildConfig.VERSION_NAME)::get,
        ),
    )

    /** Which DLC a download brings along, asked before it. */
    val dlc: DlcCoordinator = DlcCoordinator(
        scope = scope,
        state = _state,
        content = { appId -> updates.lookup(appId) ?: updates.info(appId) },
        // The store has the name and the cover; Steam itself still knows the name of what left the store.
        sources = listOf({ ids -> SteamStoreRepository.prepare(ids) }, { ids -> updates.learn(ids) }),
        face = { id ->
            val store = SteamStoreRepository.peek(id)
            DlcFace(store?.name ?: updates.info(id)?.name, store?.headerUrl)
        },
    )

    /** "DLC" on the page of an installed game: what it has, and what it could have. */
    fun manageDlc(path: String) {
        val row = _state.value.updates.rows.firstOrNull { it.game.path == path } ?: return
        dlc.manage(row) { change -> updates.changeDlc(path, change) }
    }

    /** ACCELA's own updates, from GitHub Releases. */
    val appUpdate: AppUpdateCoordinator = github.let { http ->
        AppUpdateCoordinator(
            scope = scope,
            state = _state,
            repository = AppUpdateRepository(
                source = GitHubReleases(http),
                recordFile = File(appContext.filesDir, "app_update.json"),
                apkDir = File(appContext.cacheDir, "app_update"),
                http = http,
                scope = scope,
            ),
            platform = AndroidAppUpdatePlatform(appContext),
            savedSettings = backend::savedSettings,
            gameJobRunning = { _state.value.hasActive },
            log = { level, message -> appendLog("core.app", level, message) },
        )
    }

    init {
        DownloadControl.onCancel = { cancelActiveJob() }
        scope.launch {
            backend.settings.collect { s -> _state.update { it.copy(settings = s) } }
        }
        scope.launch { refreshAll() }
        // The first look at the device may have measured the default folder: the saved one arrives from
        // disk a moment later. The same goes for every change of folder, whoever made it.
        scope.launch {
            _state.map { it.settings.destination }.distinctUntilChanged().drop(1).collect { refreshStorage() }
        }
        // A card that comes or goes takes its games and its free space along.
        scope.launch {
            StorageVolumes.changes(appContext).debounce(VOLUME_SETTLE_MS).collect { refreshStorage() }
        }
    }

    private suspend fun refreshStorage() {
        refreshDevice()
        refreshLibrary()
    }

    /** Releases coroutines and backend resources (called by [AppViewModel.onCleared]). */
    fun destroy() {
        DownloadControl.onCancel = null
        runJob?.cancel()
        searchJob?.cancel()
        AccelaDownloads.stop(appContext)
        backend.dispose()
        scope.cancel()
    }

    // =========================================================================================
    // Bootstrapping / diagnostics
    // =========================================================================================

    suspend fun refreshAll() {
        runners.refresh()
        refreshDevice()
        refreshEngine()
        refreshRecentZip()
        refreshLibrary()
        refreshHubcapAccount(silent = true)
    }

    /** Package manager, display, notification and storage lookups: binder and disk, never on main. */
    suspend fun refreshDevice() {
        val folder = _state.value.settings.destination
        val facts = withContext(Dispatchers.IO) { readDevice(folder) }
        _state.update {
            val seen = it.copy(versionName = facts.versionName, displays = facts.displays, permission = facts.permission)
            // The folder changed meanwhile: whoever changed it is already measuring the new one.
            if (it.settings.destination != folder) seen else seen.copy(
                destination = facts.destination,
                storageFreeBytes = facts.freeBytes,
                storageTotalBytes = facts.totalBytes,
            )
        }
    }

    private class DeviceFacts(
        val versionName: String,
        val displays: List<StageDisplayInfo>,
        val permission: PermissionState,
        val destination: DestinationState,
        val freeBytes: Long?,
        val totalBytes: Long?,
    )

    private fun readDevice(folder: String): DeviceFacts {
        val pm = appContext.packageManager
        val version = runCatching { pm.getPackageInfo(appContext.packageName, 0).versionName }.getOrNull() ?: "0.1.0"
        val displays = runCatching { StageDisplays.all(appContext) }.getOrDefault(emptyList())
        val notif = runCatching { NotificationManagerCompat.from(appContext).areNotificationsEnabled() }.getOrDefault(true).let { enabled ->
            when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> enabled
                appContext.applicationInfo.targetSdkVersion >= Build.VERSION_CODES.TIRAMISU ->
                    enabled && ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                else -> enabled
            }
        }
        val perms = PermissionState(
            storage = StorageProbe.hasLegacyStoragePermission(appContext),
            allFiles = StorageProbe.hasAllFilesAccess(appContext),
            notifications = notif,
            targetSdk = appContext.applicationInfo.targetSdkVersion,
        )
        // Never the internal storage in place of a card that is gone: its free space would be a lie.
        val volume = runCatching { StorageVolumes.of(appContext, folder) }.getOrNull()
        val destination = DestinationState(
            label = volume?.label,
            removable = volume?.isPrimary == false,
            missing = volume == null && StoragePaths.removableRoot(folder) != null,
        )
        return DeviceFacts(version, displays, perms, destination, volume?.freeBytes, volume?.totalBytes)
    }

    suspend fun refreshEngine() {
        val info = runCatching { engine.probe() }.getOrElse { EngineInfo(label = tr("Engine unavailable", "Motor indisponível"), tone = com.tachibanalabs.accela.ui.theme.StatusTone.ERROR) }
        _state.update { it.copy(engine = info) }
    }

    suspend fun refreshRecentZip() {
        val zip = runCatching { backend.recentZip() }.getOrNull()
        _state.update { it.copy(recentZip = zip) }
    }

    /** A change to a game's DLC that the system cut short: the game goes back to what it was. */
    private suspend fun putBackCutShort(installed: List<InstalledGame>) {
        if (_state.value.hasActive || _state.value.closingJob != null) return
        withContext(Dispatchers.IO) {
            installed.map { File(it.path) }.filter(DepotFiles::isChanging).forEach { runCatching { DepotFiles.undo(it) } }
        }
    }

    suspend fun refreshLibrary() {
        val root = _state.value.settings.destination
        _state.update { it.copy(library = it.library.copy(loading = true)) }
        val summary = runCatching { backend.scanLibrary(root) }.getOrElse { LibrarySummary(root = root) }
        putBackCutShort(summary.installed)
        val gone = withContext(Dispatchers.IO) { _state.value.lastFinished?.takeIf { it.lostItsFolder() }?.id }
        _state.update {
            // The folder changed meanwhile: a scan of the new one is on its way.
            if (it.settings.destination != root) return@update it
            val lib = summary.copy(loading = false)
            // "In library" on Hubcap results is derived from this scan — never from "zip saved".
            it.copy(library = lib, lastFinished = it.lastFinished?.takeUnless { job -> job.id == gone }, hubcap = it.hubcap.copy(results = LibraryInstallIndex.mark(it.hubcap.results, lib)))
        }
    }

    /** "Ready to play" for a game that isn't there: removed outside ACCELA, or on a card that was taken out. */
    private fun QueueJob.lostItsFolder(): Boolean {
        val path = destination?.takeIf { status == JobStatus.DONE } ?: return false
        return !File(path).exists()
    }

    /** The user deleted the game at [path]: Home and the Companion stop offering it, and the index re-syncs. */
    fun onGameDeleted(path: String) {
        _state.update { it.copy(lastFinished = it.lastFinished?.takeUnless { job -> job.isAbout(path) }) }
        scope.launch { refreshLibrary() }
    }

    // =========================================================================================
    // Logs
    // =========================================================================================

    fun appendLog(module: String, level: LogLevel, message: String) {
        val clean = sanitizeLogLine(message, _state.value.settings.hubcapApiKey)
        val line = LogLine(id = ++logSeq, time = nowTime(), module = EngineCopy.module(module), level = level, message = clean)
        logBuffer.append(line)
    }

    fun clearLogs() = logBuffer.clear()

    /** Every line so far, including the ones a console hasn't drawn yet. */
    fun logsAsText(): String = logBuffer.snapshot().joinToString("\n") { "${it.time} ${it.module} ${it.level.tag} ${it.message}" }

    // =========================================================================================
    // Queue / jobs
    // =========================================================================================

    fun newJobId(): String = "job-${++jobSeq}-${System.currentTimeMillis() % 100000}"

    /**
     * Builds a queue job from a zip file name. Name and size come from Steam's public info when it is
     * cached and stay unknown (0) otherwise, until the engine lists the zip ([EngineEvent.Details]).
     * [demo] uses the mockup catalogue (QA launches and the fake engine only).
     */
    fun buildJob(
        fileName: String,
        source: JobSource,
        displayNameOverride: String? = null,
        appIdOverride: String? = null,
        totalBytesOverride: Long? = null,
        depotsOverride: Int? = null,
        zipPath: String? = null,
        selectedDepotIds: List<String> = emptyList(),
        destinationOverride: String? = null,
        demo: Boolean = !engine.capabilities.realEngine,
        update: JobUpdate? = null,
        system: GameSystem = GameSystem.WINDOWS,
        port: JobPort? = null,
        leftDlc: Set<String> = emptySet(),
    ): QueueJob {
        val guessedId = appIdOverride ?: Regex("(\\d{5,})").find(fileName)?.groupValues?.getOrNull(1)
        val steam = updates.info(guessedId)
        val (name, size, depots) = if (demo) {
            demoMetaFor(guessedId, fileName)
        } else {
            Triple(steam?.name ?: nameFromZip(fileName, guessedId), steam?.sizeWithout(leftDlc)?.diskBytes ?: 0L, 0)
        }
        return QueueJob(
            id = newJobId(),
            fileName = fileName,
            displayName = displayNameOverride ?: name,
            appId = guessedId,
            totalBytes = totalBytesOverride ?: size,
            depotsTotal = depotsOverride ?: depots,
            phase = JobPhase.LENDO_ZIP,
            status = JobStatus.QUEUED,
            source = source,
            zipPath = zipPath,
            selectedDepotIds = selectedDepotIds,
            destinationOverride = destinationOverride,
            update = update,
            system = system,
            port = port,
            leftDlc = leftDlc,
        )
    }

    private fun nameFromZip(fileName: String, appId: String?): String {
        val base = fileName.removeSuffix(".zip").removeSuffix(".ZIP").removePrefix("accela_fetch_").replace('_', ' ').trim()
        return if (appId != null && (base.isBlank() || base.all(Char::isDigit))) "App $appId" else base.ifBlank { fileName }
    }

    /** A verified update enters the same queue as any download (it waits if another job is running). */
    private fun enqueueUpdate(request: GameUpdatesCoordinator.UpdateRequest) {
        val job = buildJob(
            fileName = request.zip.name,
            source = JobSource.HUBCAP,
            displayNameOverride = request.game.name,
            appIdOverride = request.game.appId,
            totalBytesOverride = request.ready.sizeBytes,
            depotsOverride = request.ready.depotIds.size,
            zipPath = request.zip.absolutePath,
            selectedDepotIds = request.ready.depotIds,
            destinationOverride = request.game.path,
            update = JobUpdate(
                fromBuild = request.fromBuild,
                toBuild = request.ready.toBuild,
                availableDepotIds = request.ready.availableDepotIds,
                keepSteamless = request.game.steamless,
                addedDepotIds = request.added,
                removedDepotIds = request.removed,
                dlcOnly = request.dlcOnly,
            ),
            system = request.game.system,
            port = state.value.ports.game(request.game.appId)?.versions?.firstOrNull { it.repo == request.game.port }
                ?.let { JobPort(it.repo, it.name, it.clean) },
        )
        appendLog("core.update", LogLevel.OK, "${request.game.name}: ${job.updateLabel} · ${EngineCopy.contentCount(request.ready.depotIds.size)}")
        enqueue(job)
    }

    /** A waiting job whose size is unknown (picked zip, first lookup): ask Steam once, in background. */
    private fun fillQueuedFacts(job: QueueJob) {
        val appId = job.appId ?: return
        if (job.totalBytes > 0L || !engine.capabilities.realEngine) return
        scope.launch {
            val info = updates.lookup(appId) ?: return@launch
            updateJob(job.id) {
                if (it.totalBytes > 0L) it else it.copy(
                    totalBytes = info.sizeWithout(it.leftDlc)?.diskBytes ?: 0L,
                    displayName = if (it.displayName == "App $appId") info.name ?: it.displayName else it.displayName,
                )
            }
        }
    }

    /**
     * Enqueues a job confirmed from the Depot Selection screen (ui-secondary). The engine bridge
     * receives zipPath + selectedDepotIds + destination through the [QueueJob].
     */
    fun enqueueExternalJob(
        fileName: String,
        displayName: String,
        appId: String?,
        totalBytes: Long,
        depotsTotal: Int,
        zipPath: String?,
        selectedDepotIds: List<String>,
        destinationOverride: String?,
        onQueued: () -> Unit,
    ) {
        val job = buildJob(
            fileName = fileName.ifBlank { "accela_fetch_${appId ?: "job"}.zip" },
            source = JobSource.ZIP_PICKER,
            displayNameOverride = displayName,
            appIdOverride = appId,
            totalBytesOverride = totalBytes.takeIf { it > 0L },
            depotsOverride = depotsTotal.takeIf { it > 0 },
            zipPath = zipPath,
            selectedDepotIds = selectedDepotIds,
            destinationOverride = destinationOverride,
        )
        appendLog("core.queue", LogLevel.INFO, tr("${job.fileName} confirmed", "${job.fileName} confirmado") + " · ${EngineCopy.contentCount(selectedDepotIds.size)}")
        // What comes was already chosen, DLC included.
        protection.before(job.appId, job.displayName) {
            enqueue(job)
            onQueued()
        }
    }

    /** Nothing new for PC comes straight here: [protection] and [dlc] are asked first. */
    private fun enqueue(job: QueueJob) {
        protection.onQueued(job.appId)
        dlc.onQueued(job.appId)
        appendLog("core.queue", LogLevel.INFO, tr("${job.fileName} added to the queue", "${job.fileName} adicionado à fila"))
        _state.update { st ->
            st.copy(
                jobs = st.jobs + job,
                lastFinished = if (st.lastFinished?.status == JobStatus.DONE) st.lastFinished else st.lastFinished,
            )
        }
        startNextIfIdle()
        fillQueuedFacts(job)
    }

    /** A .zip on the device. [onQueued] runs when it is in the queue: never, when its warning is closed. */
    fun enqueueFile(fileName: String, source: JobSource, zipPath: String, onQueued: () -> Unit) {
        scope.launch {
            val appId = withContext(Dispatchers.IO) { runCatching { File(zipPath).inputStream().use(ZipAppId::read) }.getOrNull() }
            enqueueAsked(appId, onQueued) { left -> buildJob(fileName, source, appIdOverride = appId, zipPath = zipPath, leftDlc = left) }
        }
    }

    /** A .zip only enters the queue after what there is to say and to ask about its game. */
    private fun enqueueAsked(appId: String?, onQueued: () -> Unit, job: (leftDlc: Set<String>) -> QueueJob) {
        val name = job(emptySet()).displayName
        protection.before(appId, name) {
            dlc.before(appId, name) { left ->
                enqueue(job(left))
                onQueued()
            }
        }
    }

    /** Receives a SAF/content Uri (picker, ACTION_VIEW, ACTION_SEND). [onQueued] as in [enqueueFile]. */
    fun addZipFromUri(uri: Uri, source: JobSource = JobSource.ZIP_PICKER, onQueued: () -> Unit) {
        scope.launch {
            val name = withContext(Dispatchers.IO) { queryZipName(uri) }
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (!name.endsWith(".zip", ignoreCase = true)) {
                appendLog("core.queue", LogLevel.WARN, tr("File ignored (not a .zip): $name", "Arquivo ignorado (não é .zip): $name"))
                return@launch
            }
            val appId = withContext(Dispatchers.IO) {
                runCatching { appContext.contentResolver.openInputStream(uri)?.use(ZipAppId::read) }.getOrNull()
            }
            enqueueAsked(appId, onQueued) { left -> buildJob(name, source, appIdOverride = appId, zipPath = uri.toString(), leftDlc = left) }
        }
    }

    private fun queryZipName(uri: Uri): String {
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: tr("file.zip", "arquivo.zip")
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
            }
        }.getOrNull() ?: fallback
    }

    private fun updateJob(jobId: String, transform: (QueueJob) -> QueueJob) {
        _state.update { st ->
            st.copy(jobs = st.jobs.map { if (it.id == jobId) transform(it) else it })
        }
    }

    /** Mantém a notificação de progresso sincronizada com o job em execução. */
    private fun pushProgressNotification(jobId: String) {
        val st = _state.value
        val job = st.jobs.firstOrNull { it.id == jobId } ?: return
        if (job.status != JobStatus.RUNNING) return
        val notice = ProgressNotice(job.id, job.titleLabel, job.progress, job.detail, st.settings.notificationsEnabled)
        if (!progressNotices.shouldSend(notice)) return
        AccelaDownloads.update(
            context = appContext,
            jobId = job.id,
            title = job.titleLabel,
            progress = job.progress,
            bytesDone = job.bytesDone,
            bytesTotal = job.bytesTotal,
            speedBps = job.speedBps,
            detail = job.detail,
            notificationsEnabled = st.settings.notificationsEnabled,
        )
    }

    private fun startNextIfIdle() {
        val st = _state.value
        if (runJob?.isActive == true) return
        if (st.jobs.any { it.status == JobStatus.RUNNING }) return
        val next = st.jobs.firstOrNull { it.status == JobStatus.QUEUED } ?: return
        val nextQueuedName = st.jobs.firstOrNull { it.status == JobStatus.QUEUED && it.id != next.id }?.fileName
        val started = next.copy(
            status = JobStatus.RUNNING,
            phase = JobPhase.LENDO_ZIP,
            progress = null,
            detail = tr("Reading the zip…", "Lendo o zip…"),
            bytesDone = 0L,
            bytesTotal = 0L,
            speedBps = 0L,
        )
        _state.update { s ->
            s.copy(
                jobs = s.jobs.map { if (it.id == started.id) started else it },
                lastFinished = null,
            )
        }
        val startSettings = _state.value.settings
        progressNotices.reset()
        AccelaDownloads.start(
            context = appContext,
            jobId = started.id,
            title = started.titleLabel,
            fileName = started.fileName,
            notificationsEnabled = startSettings.notificationsEnabled,
            keepWifi = startSettings.keepWifi,
        )
        runJob = scope.launch {
            try {
                engine.run(started, _state.value.settings, nextQueuedName, steamInfo = updates::lookup)
                    .coalesceTicks()
                    .flowOn(Dispatchers.Default)
                    .collect { event -> handleEngineEvent(started.id, event) }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                handleEngineEvent(
                    started.id,
                    EngineEvent.Failed(
                        title = tr("Something left the Wired", "Algo saiu do Wired"),
                        message = t.message?.takeIf { it.isNotBlank() } ?: tr("Unexpected engine failure.", "Falha inesperada no motor."),
                        code = t.javaClass.simpleName,
                    ),
                )
            }
        }
    }

    private fun handleEngineEvent(jobId: String, event: EngineEvent) {
        when (event) {
            is EngineEvent.Log -> appendLog(event.module, event.level, event.message)
            is EngineEvent.Phase -> {
                updateJob(jobId) {
                    it.copy(phase = event.phase, progress = event.progress, detail = it.liveDetail(event.detail), speedBps = if (event.phase == JobPhase.BAIXANDO) it.speedBps else 0L)
                }
                pushProgressNotification(jobId)
            }
            is EngineEvent.Details -> updateJob(jobId) {
                it.copy(
                    displayName = event.name ?: it.displayName,
                    appId = it.appId ?: event.appId,
                    totalBytes = event.totalBytes.takeIf { b -> b > 0L } ?: it.totalBytes,
                    depotsTotal = event.depotsTotal,
                )
            }
            is EngineEvent.Destination -> updateJob(jobId) { it.copy(folder = event.path, folderIsNew = event.isNew) }
            is EngineEvent.Progress -> {
                updateJob(jobId) {
                    val p = if (event.bytesTotal > 0L) (event.bytesDone.toFloat() / event.bytesTotal).coerceIn(0f, 1f) else it.progress
                    it.copy(
                        phase = JobPhase.BAIXANDO,
                        progress = p,
                        bytesDone = event.bytesDone,
                        bytesTotal = event.bytesTotal,
                        speedBps = event.speedBps,
                        detail = event.detail?.let { d -> it.liveDetail(d) } ?: it.detail,
                        depotsDone = event.depotsDone ?: it.depotsDone,
                        depotsTotal = event.depotsTotal ?: it.depotsTotal,
                        totalBytes = event.bytesTotal,
                    )
                }
                pushProgressNotification(jobId)
            }
            is EngineEvent.Done -> {
                val current = _state.value.jobs.firstOrNull { it.id == jobId }
                val finished = current?.copy(
                    status = JobStatus.DONE,
                    phase = JobPhase.CONCLUIDO,
                    progress = 1f,
                    update = current.update?.copy(toBuild = event.buildId ?: current.update.toBuild),
                    speedBps = 0L,
                    destination = event.destination,
                    goldbergApplied = event.goldbergApplied,
                    steamlessApplied = event.steamlessApplied,
                    bytesTotal = event.gameBytes,
                    bytesDone = event.gameBytes,
                    totalBytes = event.gameBytes,
                    elapsedMs = event.elapsedMs,
                    depotsDone = current.depotsTotal,
                )?.let { it.copy(detail = it.doneLabel) }
                if (finished != null) {
                    appendLog("core.process", LogLevel.OK, tr("Saved to ${event.destination}", "Salvo em ${event.destination}"))
                    _state.update { st ->
                        st.copy(
                            jobs = st.jobs.filterNot { it.id == jobId },
                            lastFinished = finished,
                            closingJob = finished.closing() ?: st.closingJob,
                        )
                    }
                    val stNow = _state.value
                    AccelaDownloads.finish(
                        context = appContext,
                        jobId = jobId,
                        title = finished.displayName.ifBlank { finished.fileName },
                        success = true,
                        message = if (finished.isUpdate) finished.doneLabel else tr("Saved to ${event.destination}", "Salvo em ${event.destination}"),
                        notificationsEnabled = stNow.settings.notificationsEnabled,
                        toInstall = finished.port?.let { port ->
                            stNow.ports.game(finished.appId)?.versions?.firstOrNull { it.repo == port.repo }?.let { !stNow.ports.has(it) }
                        } == true,
                    )
                }
                if (finished?.isUpdate == true) updates.onGameUpdated(finished.destinationOverride ?: event.destination)
                // The game now exists in the destination → Hubcap flips to "In library".
                resyncLibraryAfter(jobId, runJob) { finished?.let(ports::onContentReady) }
                runJob = null
                startNextIfIdle()
            }
            is EngineEvent.Failed -> {
                val failed = _state.value.jobs.firstOrNull { it.id == jobId }?.copy(
                    status = JobStatus.FAILED,
                    phase = JobPhase.FALHOU,
                    speedBps = 0L,
                    errorTitle = event.title,
                    errorMessage = event.message,
                    errorCode = EngineCopy.code(event.code),
                    elapsedMs = event.elapsedMs,
                )
                if (failed != null) {
                    appendLog("core.process", LogLevel.ERROR, "${event.title}: ${event.message} (${EngineCopy.code(event.code)})")
                    _state.update { st ->
                        st.copy(
                            jobs = st.jobs.filterNot { it.id == jobId },
                            lastFinished = failed,
                            closingJob = failed.closing() ?: st.closingJob,
                        )
                    }
                    val stNow = _state.value
                    AccelaDownloads.finish(
                        context = appContext,
                        jobId = jobId,
                        title = failed.displayName.ifBlank { failed.fileName },
                        success = false,
                        message = "${event.title}: ${event.message}",
                        notificationsEnabled = stNow.settings.notificationsEnabled,
                    )
                }
                // Failed jobs never count as installed; the bridge removes the partial folder in
                // its `finally`, which runs after this event — re-scan once the run completed.
                resyncLibraryAfter(jobId, runJob)
                runJob = null
            }
        }
    }

    fun cancelActiveJob() {
        val active = _state.value.activeJob ?: return
        val cancelledRun = runJob
        runJob?.cancel()
        runJob = null
        stopEngineAndResync(active.id, cancelledRun)
        val cancelled = active.copy(
            status = JobStatus.CANCELLED,
            phase = JobPhase.FALHOU,
            speedBps = 0L,
            progress = active.progress,
            errorTitle = active.cancelledMessage().removeSuffix("."),
            errorMessage = if (active.isDlcOnly) {
                tr("Your game is as it was before.", "Seu jogo ficou como estava antes.")
            } else if (active.isUpdate) {
                tr(
                    "The update is incomplete. Update again from the Library to finish it.",
                    "A atualização ficou incompleta. Atualize de novo pela Biblioteca para terminar.",
                )
            } else {
                tr(
                    "Current progress was discarded. You can download it again later.",
                    "O progresso atual foi descartado. Você pode baixar de novo depois.",
                )
            },
            errorCode = "CANCELLED_BY_USER",
        )
        appendLog("core.process", LogLevel.WARN, tr("Cancelled by you: ${active.fileName}", "Cancelado por você: ${active.fileName}"))
        _state.update { st ->
            st.copy(jobs = st.jobs.filterNot { it.id == active.id }, lastFinished = cancelled, closingJob = cancelled.closing() ?: st.closingJob)
        }
        val stNow = _state.value
        AccelaDownloads.finish(
            context = appContext,
            jobId = active.id,
            title = active.displayName.ifBlank { active.fileName },
            success = false,
            message = active.cancelledMessage(),
            notificationsEnabled = stNow.settings.notificationsEnabled,
            cancelled = true,
        )
        startNextIfIdle()
    }

    private fun QueueJob.cancelledMessage(): String =
        if (readsAsUpdate) tr("Update cancelled.", "Atualização cancelada.") else tr("Download cancelled.", "Download cancelado.")

    /** "Updating · Content 1 of 2": every screen that shows the live detail says it is an update. */
    private fun QueueJob.liveDetail(detail: String): String =
        if (isUpdate) "${if (isDlcOnly) updateLabel else tr("Updating", "Atualizando")} · $detail" else detail

    /** Mobile-style: cancel without leaving an error card. */
    fun cancelActiveJobQuietly() {
        val active = _state.value.activeJob ?: return
        val cancelledRun = runJob
        runJob?.cancel()
        runJob = null
        stopEngineAndResync(active.id, cancelledRun)
        appendLog("core.process", LogLevel.WARN, tr("Cancelled by you: ${active.fileName}", "Cancelado por você: ${active.fileName}"))
        _state.update { st ->
            st.copy(
                jobs = st.jobs.filterNot { it.id == active.id },
                lastFinished = null,
                closingJob = active.copy(status = JobStatus.CANCELLED).closing() ?: st.closingJob,
            )
        }
        val stNow = _state.value
        AccelaDownloads.finish(
            context = appContext,
            jobId = active.id,
            title = active.displayName.ifBlank { active.fileName },
            success = false,
            message = active.cancelledMessage(),
            notificationsEnabled = stNow.settings.notificationsEnabled,
            cancelled = true,
        )
        startNextIfIdle()
    }

    /**
     * Kills the engine process right away (cancelling the collector alone leaves proot running until
     * its next output line), then re-scans the Library once the bridge removed the partial folder.
     */
    private fun resyncLibraryAfter(jobId: String, run: Job?, then: () -> Unit = {}) {
        scope.launch {
            run?.join()
            closed(jobId)
            refreshStorage()
            then()
        }
    }

    private fun stopEngineAndResync(jobId: String, cancelledRun: Job?) {
        scope.launch {
            runCatching { engine.cancel(jobId) }
            // The run coroutine completes after the bridge's cleanup (its `finally`) has finished.
            cancelledRun?.join()
            closed(jobId)
            refreshStorage()
        }
    }

    /** A job that never got to a folder leaves nothing to wait for. */
    private fun QueueJob.closing(): QueueJob? = takeIf { it.folder != null }

    private fun closed(jobId: String) =
        _state.update { if (it.closingJob?.id == jobId) it.copy(closingJob = null) else it }

    fun removeQueued(jobId: String) {
        val job = _state.value.jobs.firstOrNull { it.id == jobId } ?: return
        if (job.isActive) return
        appendLog("core.queue", LogLevel.WARN, tr("${job.fileName} removed from the queue", "${job.fileName} removido da fila"))
        _state.update { st -> st.copy(jobs = st.jobs.filterNot { it.id == jobId }) }
    }

    fun moveUp(jobId: String) {
        _state.update { st ->
            val list = st.jobs.toMutableList()
            val i = list.indexOfFirst { it.id == jobId }
            if (i <= 0) return@update st
            if (list[i - 1].isActive) return@update st
            val item = list.removeAt(i)
            list.add(i - 1, item)
            st.copy(jobs = list)
        }
    }

    fun moveDown(jobId: String) {
        _state.update { st ->
            val list = st.jobs.toMutableList()
            val i = list.indexOfFirst { it.id == jobId }
            if (i < 0 || i >= list.lastIndex) return@update st
            if (list[i + 1].isActive) return@update st
            val item = list.removeAt(i)
            list.add(i + 1, item)
            st.copy(jobs = list)
        }
    }

    fun clearQueue() {
        _state.update { st ->
            st.copy(jobs = st.jobs.filter { it.isActive })
        }
    }

    fun retryLast() {
        val last = _state.value.lastFinished ?: return
        if (last.status != JobStatus.FAILED) return
        val retry = last.copy(
            id = newJobId(),
            status = JobStatus.QUEUED,
            phase = JobPhase.LENDO_ZIP,
            progress = null,
            bytesDone = 0L,
            bytesTotal = 0L,
            speedBps = 0L,
            detail = tr("Waiting…", "Aguardando…"),
            errorTitle = null,
            errorMessage = null,
            errorCode = null,
            elapsedMs = 0L,
            destination = null,
            folder = null,
            folderIsNew = false,
            goldbergApplied = false,
            steamlessApplied = false,
        )
        appendLog("core.process", LogLevel.INFO, tr("Trying again: ${retry.fileName}", "Tentando de novo: ${retry.fileName}"))
        _state.update { st -> st.copy(jobs = listOf(retry) + st.jobs, lastFinished = null) }
        startNextIfIdle()
    }

    fun dismissLast() {
        _state.update { it.copy(lastFinished = null) }
    }

    // =========================================================================================
    // Hubcap
    // =========================================================================================

    suspend fun refreshHubcapAccount(silent: Boolean = false) {
        val settings = _state.value.settings
        if (settings.hubcapApiKey.isBlank()) {
            _state.update { st ->
                st.copy(hubcap = st.hubcap.copy(account = HubcapAccount(status = HubcapStatus.NO_KEY)))
            }
            return
        }
        if (!silent) {
            _state.update { st -> st.copy(hubcap = st.hubcap.copy(account = st.hubcap.account.copy(status = HubcapStatus.CHECKING))) }
        }
        try {
            // An answer with the account's own data is the proof; a slow public health check isn't.
            val account = backend.hubcapTest(settings.hubcapApiKey)
            _state.update { st -> st.copy(hubcap = st.hubcap.copy(account = account)) }
        } catch (e: HubcapCallException) {
            _state.update { st ->
                st.copy(
                    hubcap = st.hubcap.copy(
                        account = st.hubcap.account.copy(
                            status = e.failure.kind.accountStatus,
                            failure = e.failure,
                            lastCheck = nowHm(),
                        ),
                    ),
                )
            }
            if (!silent) appendLog("hubcap.api", LogLevel.ERROR, "${e.failure.title} — ${e.failure.technical ?: e.failure.kind.name}")
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            _state.update { st ->
                st.copy(hubcap = st.hubcap.copy(account = HubcapAccount(status = HubcapStatus.OFFLINE, failure = HubcapFailure.offline(t.message))))
            }
        }
    }

    /** Saves the key and validates it (health + stats). */
    fun saveAndTestKey(key: String) {
        val clean = key.trim()
        // Before the save, so whoever waits for the result never reads the previous one.
        if (clean.isNotEmpty()) markTesting()
        scope.launch {
            // Test what was just saved: `state` only receives the new settings a moment later, and
            // reading it here made the very first key fail as if none had been pasted.
            val saved = backend.updateSettings { it.copy(hubcapApiKey = clean) }
            testKey(saved)
        }
    }

    fun testHubcap() = testKey(_state.value.settings)

    private fun markTesting() {
        _state.update { st -> st.copy(hubcap = st.hubcap.copy(testState = TestState.TESTING, testMessage = Phrase("Testing your Hubcap key…", "Testando sua chave do Hubcap…"))) }
    }

    private fun testKey(settings: AppSettings) {
        val key = settings.hubcapApiKey
        scope.launch {
            if (key.isBlank()) {
                _state.update { st ->
                    st.copy(
                        hubcap = st.hubcap.copy(
                            testState = TestState.ERROR,
                            testMessage = Phrase("Paste your Hubcap key to connect.", "Cole sua chave do Hubcap para conectar."),
                            account = HubcapAccount(status = HubcapStatus.NO_KEY),
                        ),
                    )
                }
                return@launch
            }
            markTesting()
            appendLog("hubcap.api", LogLevel.INFO, tr("Testing the key ${settings.maskedKey()}", "Testando a chave ${settings.maskedKey()}"))
            try {
                val account = backend.hubcapTest(key)
                _state.update { st ->
                    st.copy(
                        hubcap = st.hubcap.copy(
                            testState = TestState.OK,
                            testMessage = Phrase("Connected as ${account.username} · ${account.dailyUsage}/${account.dailyLimit} today", "Conectado como ${account.username} · ${account.dailyUsage}/${account.dailyLimit} hoje"),
                            account = account,
                        ),
                    )
                }
                appendLog("hubcap.api", LogLevel.OK, tr("Valid key · ${account.username} · ${account.dailyUsage}/${account.dailyLimit} today", "Chave válida · ${account.username} · ${account.dailyUsage}/${account.dailyLimit} hoje"))
            } catch (e: HubcapCallException) {
                _state.update { st ->
                    st.copy(
                        hubcap = st.hubcap.copy(
                            testState = TestState.ERROR,
                            testMessage = e.failure.sentence,
                            account = st.hubcap.account.copy(
                                status = e.failure.kind.accountStatus,
                                failure = e.failure,
                                lastCheck = nowHm(),
                            ),
                        ),
                    )
                }
                appendLog("hubcap.api", LogLevel.ERROR, "${e.failure.title} — ${e.failure.technical ?: e.failure.kind.name}")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _state.update { st ->
                    st.copy(
                        hubcap = st.hubcap.copy(
                            testState = TestState.ERROR,
                            testMessage = Phrase("No connection to Hubcap. Check your internet connection.", "Sem conexão com o Hubcap. Verifique sua internet."),
                            // An older "key refused" must not outlive a test that never got an answer.
                            account = st.hubcap.account.copy(
                                status = HubcapStatus.OFFLINE,
                                failure = HubcapFailure.offline(t.message),
                                lastCheck = nowHm(),
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun clearApiKey() {
        scope.launch {
            backend.updateSettings { it.copy(hubcapApiKey = "") }
            _state.update { st ->
                st.copy(hubcap = st.hubcap.copy(testState = TestState.IDLE, testMessage = null, results = emptyList(), searchState = SearchState.IDLE, failure = null, account = HubcapAccount(status = HubcapStatus.NO_KEY)))
            }
        }
    }

    /** Called on each keystroke; debounces 350 ms and searches when there are ≥2 characters. */
    fun onSearchQueryChange(query: String) {
        _state.update { st -> st.copy(hubcap = st.hubcap.copy(query = query)) }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _state.update { st ->
                st.copy(hubcap = st.hubcap.copy(searchState = SearchState.IDLE, failure = null, results = emptyList(), totalCount = 0, rawTotal = 0, hiddenCount = 0))
            }
            return
        }
        searchJob = scope.launch {
            delay(350)
            runSearch(query.trim())
        }
    }

    fun submitSearch(query: String = _state.value.hubcap.query) {
        val q = query.trim()
        if (q.length < 2) return
        _state.update { st -> st.copy(hubcap = st.hubcap.copy(query = q)) }
        searchJob?.cancel()
        searchJob = scope.launch { runSearch(q) }
    }

    fun selectRecentSearch(query: String) {
        _state.update { st -> st.copy(hubcap = st.hubcap.copy(query = query)) }
        submitSearch(query)
    }

    fun refreshSearch() {
        val q = _state.value.hubcap.lastSearchedQuery.ifBlank { _state.value.hubcap.query.trim() }
        if (q.length >= 2) submitSearch(q)
    }

    private suspend fun runSearch(query: String) {
        val st = _state.value
        val key = st.settings.hubcapApiKey
        if (key.isBlank()) {
            _state.update { s ->
                s.copy(
                    hubcap = s.hubcap.copy(
                        searchState = SearchState.ERROR,
                        results = emptyList(),
                        failure = HubcapFailure(
                            HubcapErrorKind.MISSING_KEY,
                            Phrase("Connect your Hubcap key", "Conecte sua chave do Hubcap"),
                            Phrase("Search and downloads use your Hubcap key. Paste it in Settings → Account.", "A busca e os downloads usam a sua chave do Hubcap. Cole em Ajustes → Conta."),
                        ),
                        lastSearchedQuery = query,
                    ),
                )
            }
            return
        }
        val seq = ++searchSeq
        _state.update { s ->
            s.copy(hubcap = s.hubcap.copy(searchState = SearchState.LOADING, failure = null, lastSearchedQuery = query))
        }
        appendLog("hubcap.api", LogLevel.INFO, tr("Searching for “$query”", "Buscando “$query”"))
        try {
            val outcome = backend.hubcapSearch(
                apiKey = key,
                query = query,
                sort = st.hubcap.sort,
                includeHidden = st.hubcap.includeHidden,
            )
            if (seq != searchSeq) return
            val recent = (listOf(query) + _state.value.settings.recentSearches.filterNot { it.equals(query, ignoreCase = true) }).take(4)
            backend.updateSettings { it.copy(recentSearches = recent) }
            _state.update { s ->
                s.copy(
                    hubcap = s.hubcap.copy(
                        searchState = SearchState.SUCCESS,
                        results = LibraryInstallIndex.mark(outcome.results, s.library).map { it.withSteam(updates.info(it.appId)) },
                        totalCount = outcome.totalCount,
                        rawTotal = outcome.rawTotal,
                        hiddenCount = outcome.hiddenCount,
                        failure = null,
                        recentQueries = recent,
                        downloadingAppId = s.hubcap.downloadingAppId,
                        // A busca funcionou: a sessão/API key está válida — limpa erro/teste antigo.
                        account = s.hubcap.account.copy(
                            status = HubcapStatus.ONLINE,
                            failure = null,
                            lastCheck = nowHm(),
                        ),
                        testState = if (s.hubcap.testState == TestState.ERROR) TestState.OK else s.hubcap.testState,
                        testMessage = if (s.hubcap.testState == TestState.ERROR) Phrase("Connected · valid key", "Conectado · chave válida") else s.hubcap.testMessage,
                    ),
                )
            }
            updates.onSearchResults(outcome.results)
            appendLog("hubcap.api", LogLevel.OK, tr("Results: ${outcome.results.size} · hidden: ${outcome.hiddenCount} · total: ${outcome.totalCount}", "Resultados: ${outcome.results.size} · ocultos: ${outcome.hiddenCount} · total: ${outcome.totalCount}"))
        } catch (e: HubcapCallException) {
            if (seq != searchSeq) return
            _state.update { s ->
                s.copy(
                    hubcap = s.hubcap.copy(
                        searchState = SearchState.ERROR,
                        failure = e.failure,
                        results = emptyList(),
                        totalCount = 0,
                        rawTotal = 0,
                        hiddenCount = 0,
                        account = if (e.failure.kind == HubcapErrorKind.CLOUDFLARE || e.failure.kind == HubcapErrorKind.UNAUTHORIZED) s.hubcap.account.copy(status = e.failure.kind.accountStatus, failure = e.failure, lastCheck = nowHm()) else s.hubcap.account,
                    ),
                )
            }
            appendLog("hubcap.api", LogLevel.ERROR, "${e.failure.title} — ${e.failure.technical ?: e.failure.kind.name}")
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (seq != searchSeq) return
            _state.update { s ->
                s.copy(
                    hubcap = s.hubcap.copy(
                        searchState = SearchState.ERROR,
                        failure = HubcapFailure.offline(t.message),
                        results = emptyList(),
                    ),
                )
            }
        }
    }

    fun setSort(sort: SearchSort) {
        _state.update { st -> st.copy(hubcap = st.hubcap.copy(sort = sort)) }
        val q = _state.value.hubcap.query.trim()
        if (q.length >= 2) submitSearch(q)
    }

    fun toggleIncludeHidden() {
        _state.update { st -> st.copy(hubcap = st.hubcap.copy(includeHidden = !st.hubcap.includeHidden)) }
        val q = _state.value.hubcap.query.trim()
        if (q.length >= 2) submitSearch(q)
    }

    fun clearSearch() {
        searchJob?.cancel()
        _state.update { st ->
            st.copy(
                hubcap = st.hubcap.copy(
                    query = "",
                    results = emptyList(),
                    totalCount = 0,
                    rawTotal = 0,
                    hiddenCount = 0,
                    searchState = SearchState.IDLE,
                    failure = null,
                    lastSearchedQuery = "",
                ),
            )
        }
    }

    /** Opens a game of the Library: in its Android version when the copy is for one, in a PC game app otherwise. */
    fun openGame(name: String, path: String?, appId: String?) {
        val port = _state.value.portFor(path)
        if (port != null) ports.play(port.first, port.second) else runners.open(name, path, appId)
    }

    /**
     * Downloads the manifest zip then enqueues it. [onResult] receives true when queued, and is not called when
     * the person gives up at the warning of a protected game. With [android], the copy is the one the chosen
     * Android version uses, and its app comes along: what protects the PC game doesn't matter to it.
     */
    fun downloadFromHubcap(result: HubcapResult, android: Boolean = false, onResult: (Boolean) -> Unit) {
        val st = _state.value
        if (st.hubcap.downloadingAppId != null) return
        val key = st.settings.hubcapApiKey
        if (key.isBlank()) {
            _state.update { s ->
                s.copy(
                    hubcap = s.hubcap.copy(
                        downloadFailure = HubcapFailure(
                            HubcapErrorKind.MISSING_KEY,
                            Phrase("No Hubcap key", "Sem chave do Hubcap"),
                            Phrase("Add your key in Settings to download.", "Adicione sua chave em Ajustes para baixar."),
                        ),
                        downloadFailureAppId = result.appId,
                    ),
                )
            }
            onResult(false)
            return
        }
        // The button answers at once, also while Steam is still being asked about the game.
        markDownloading(result.appId)
        if (android) return fetchManifest(result, key, android = true, onResult)
        protection.before(result.appId, result.name, onWarning = { markDownloading(null) }) {
            scope.launch {
                myTurn(result.appId)
                dlc.before(result.appId, result.name, onAsk = { markDownloading(null) }) { left ->
                    scope.launch {
                        myTurn(result.appId)
                        fetchManifest(result, key, android = false, onResult, leftDlc = left)
                    }
                }
            }
        }
    }

    /** Answered while another game's zip was on its way: one at a time. */
    private suspend fun myTurn(appId: String) {
        _state.first { it.hubcap.downloadingAppId.let { id -> id == null || id == appId } }
        markDownloading(appId)
    }

    private fun markDownloading(appId: String?) = _state.update { s ->
        s.copy(hubcap = s.hubcap.copy(downloadingAppId = appId, downloadFraction = null, downloadFailure = null, downloadFailureAppId = null))
    }

    private fun fetchManifest(result: HubcapResult, key: String, android: Boolean, onResult: (Boolean) -> Unit, leftDlc: Set<String> = emptySet()) {
        markDownloading(result.appId)
        val port = if (android) ports.request(result.appId) else null
        appendLog("hubcap.api", LogLevel.INFO, tr("Getting the zip of ${result.name} · AppID ${result.appId}", "Baixando o zip de ${result.name} · AppID ${result.appId}"))
        scope.launch {
            try {
                backend.hubcapDownload(key, result.appId) { fraction ->
                    _state.update { s -> s.copy(hubcap = s.hubcap.copy(downloadFraction = fraction)) }
                }
                val savedZip = runCatching { backend.manifestFile(result.appId) }.getOrNull()
                val job = buildJob(
                    fileName = "accela_fetch_${result.appId}.zip",
                    source = JobSource.HUBCAP,
                    displayNameOverride = result.name,
                    appIdOverride = result.appId,
                    zipPath = savedZip?.absolutePath,
                    system = port?.first ?: GameSystem.WINDOWS,
                    port = port?.second,
                    leftDlc = leftDlc,
                )
                _state.update { s ->
                    s.copy(
                        // Manifest zip saved + job queued ≠ installed: `downloaded` ("In library")
                        // only flips after the job finishes and the Library scan lists the game.
                        hubcap = s.hubcap.copy(
                            downloadingAppId = null,
                            downloadFraction = null,
                        ),
                    )
                }
                appendLog("hubcap.api", LogLevel.OK, tr("Zip saved: accela_fetch_${result.appId}.zip", "Zip salvo: accela_fetch_${result.appId}.zip"))
                enqueue(job)
                if (port != null) ports.fetchAhead(result.appId)
                onResult(true)
            } catch (e: HubcapCallException) {
                _state.update { s ->
                    s.copy(hubcap = s.hubcap.copy(downloadingAppId = null, downloadFraction = null, downloadFailure = e.failure, downloadFailureAppId = result.appId))
                }
                appendLog("hubcap.api", LogLevel.ERROR, tr("Couldn't get the zip: ${e.failure.title}", "Falha ao baixar o zip: ${e.failure.title}"))
                onResult(false)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _state.update { s ->
                    s.copy(
                        hubcap = s.hubcap.copy(
                            downloadingAppId = null,
                            downloadFraction = null,
                            downloadFailure = HubcapFailure.offline(t.message),
                            downloadFailureAppId = result.appId,
                        ),
                    )
                }
                onResult(false)
            }
        }
    }

    fun dismissDownloadFailure() {
        _state.update { s -> s.copy(hubcap = s.hubcap.copy(downloadFailure = null, downloadFailureAppId = null)) }
    }

    fun openCloudflareVerification() {
        val last = _state.value.hubcap.lastSearchedQuery.ifBlank { _state.value.hubcap.query.trim() }
        appendLog("hubcap.api", LogLevel.WARN, tr("Hubcap asked for a check · opening it", "O Hubcap pediu uma verificação · abrindo"))
        _state.update { s -> s.copy(hubcap = s.hubcap.copy(cloudflareOpen = true)) }
        lastCloudflareQuery = last.ifBlank { "fear" }
    }

    private var lastCloudflareQuery: String = "fear"

    fun closeCloudflareVerification() {
        _state.update { s -> s.copy(hubcap = s.hubcap.copy(cloudflareOpen = false)) }
    }

    /** "Já verifiquei": retries the failed call using the WebView session cookies. */
    fun onCloudflareVerified() {
        backend.onWebVerificationSolved()
        _state.update { s ->
            s.copy(
                hubcap = s.hubcap.copy(
                    cloudflareOpen = false,
                    failure = null,
                    account = s.hubcap.account.copy(status = HubcapStatus.ONLINE, failure = null),
                ),
            )
        }
        appendLog("hubcap.api", LogLevel.OK, tr("Check completed · trying again", "Verificação concluída · tentando de novo"))
        scope.launch {
            // The challenge may have interrupted an update started from the Library: finish that instead.
            if (updates.resumeAfterVerification()) {
                refreshHubcapAccount(silent = true)
                return@launch
            }
            refreshHubcapAccount(silent = false)
            val q = _state.value.hubcap.lastSearchedQuery.ifBlank { lastCloudflareQuery }
            submitSearch(q)
        }
    }

    // =========================================================================================
    // Settings
    // =========================================================================================

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch { backend.updateSettings(transform) }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings {
        it.copy(themeMode = mode.storageValue, accentColor = if (mode == ThemeMode.SONIC) AccentPreset.AMBER_SONIC.hex else it.accentColor)
    }

    fun setAccent(preset: AccentPreset) = updateSettings { it.copy(accentColor = preset.hex, themeMode = ThemeMode.ACCELA.storageValue) }

    fun setPureBlack(enabled: Boolean) = updateSettings { it.copy(pureBlack = enabled) }

    fun setGifEnabled(enabled: Boolean) = updateSettings { it.copy(gifEnabled = enabled) }

    fun setDestination(path: String) {
        // The Library and the free space follow the saved folder (see `init`).
        updateSettings { it.copy(destination = StoragePaths.normalize(path)) }
    }

    fun setMaxDownloads(value: Int) = updateSettings { it.copy(maxDownloads = value.coerceIn(1, 16)) }

    fun setRunSteamless(enabled: Boolean) = updateSettings { it.copy(runSteamless = enabled) }

    fun setKeepWifi(enabled: Boolean) = updateSettings { it.copy(keepWifi = enabled) }

    fun setAutoSkip(enabled: Boolean) = updateSettings { it.copy(autoSkipSingleChoice = enabled) }

    fun setNotifications(enabled: Boolean) = updateSettings { it.copy(notificationsEnabled = enabled) }

    fun onForeground() {
        appUpdate.onForeground()
    }

    fun onBackground() {
        appUpdate.onBackground()
    }

    fun setShowLogs(enabled: Boolean) = updateSettings { it.copy(showLogs = enabled) }

    fun setHapticsEnabled(enabled: Boolean) = updateSettings { it.copy(hapticsEnabled = enabled) }

    fun setReduceDynamicBlur(enabled: Boolean) = updateSettings { it.copy(reduceDynamicBlur = enabled) }

    fun setNotifyUpdates(enabled: Boolean) {
        updateSettings { it.copy(notifyUpdates = enabled) }
        appUpdate.onNotifyChanged(enabled)
    }

    fun setCommunityEnabled(enabled: Boolean) = updateSettings { it.copy(communityEnabled = enabled) }

    fun setSecondScreenEnabled(enabled: Boolean) = updateSettings { it.copy(secondScreenEnabled = enabled) }

    fun setSecondScreenMode(mode: String) = updateSettings { it.copy(secondScreenMode = mode) }

    fun unlockSonic() {
        updateSettings { it.copy(sonicUnlocked = true) }
    }

    fun setGameNativeHintDismissed(dismissed: Boolean) = updateSettings { it.copy(gameNativeHintDismissed = dismissed) }

    fun resetSettings() {
        scope.launch {
            val before = _state.value.settings
            val after = backend.updateSettings { it.restoredDefaults() }
            if (!before.notifyUpdates) appUpdate.onNotifyChanged(after.notifyUpdates)
            appendLog("core.settings", LogLevel.INFO, tr("Default settings restored", "Ajustes restaurados para o padrão"))
        }
    }

    // =========================================================================================
    // Demo / QA hooks (used by `adb am start ... --es accela_demo ...`; never auto-run)
    // =========================================================================================

    /**
     * Seeds a rich demo state for visual QA/screenshots:
     *  - "processing" → queue with 1002300.zip + 4131730.zip running (42% at ~17 s);
     *  - "running" → a download that only exists on screen, with two games waiting;
     *  - "success" / "error" → last finished job in that state;
     *  - "hubcap" → demo key + search "fear";
     *  - "idle" / "settings" / "status" → demo key + account stats + recent zip.
     */
    fun applyDemo(kind: String?) {
        if (kind.isNullOrBlank() || demoApplied) return
        demoApplied = true
        scope.launch {
            // QA seed only: never touch the API key or the second-screen preference here. At cold
            // start the UI state may not be hydrated yet, and writing settings blindly could erase
            // the user's key or disable their Companion. Only seed recent searches when empty.
            if (_state.value.settings.recentSearches.isEmpty()) {
                runCatching { backend.updateSettings { it.copy(recentSearches = it.recentSearches.ifEmpty { DEMO_RECENT_SEARCHES }) } }
            }
            _state.update { st ->
                st.copy(
                    recentZip = st.recentZip ?: RecentZip("1002300.zip", 1_468_006L, "/sdcard/Download/1002300.zip", System.currentTimeMillis()),
                )
            }
            refreshHubcapAccount(silent = true)
            when (kind.lowercase()) {
                "processing" -> {
                    submitSearch("fear")
                    delay(200)
                    val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath
                    val recent = _state.value.recentZip
                    val path1002300 = recent?.takeIf { it.name == "1002300.zip" }?.path ?: "$dl/1002300.zip"
                    val path4131730 = "$dl/4131730.zip"
                    enqueue(buildJob("1002300.zip", JobSource.RECENT_ZIP, zipPath = path1002300, demo = true))
                    enqueue(buildJob("4131730.zip", JobSource.RECENT_ZIP, zipPath = path4131730, demo = true))
                }
                "running" -> runDemoDownload()
                "success" -> {
                    setDemoFinished(done = true)
                }
                "error" -> {
                    setDemoFinished(done = false)
                }
                "hubcap" -> {
                    submitSearch("fear")
                }
                else -> {
                    // idle / settings / status: nothing else to seed
                }
            }
        }
    }

    private fun demoGame(): QueueJob =
        buildJob("367520.zip", JobSource.RECENT_ZIP, displayNameOverride = "Hollow Knight", appIdOverride = "367520", demo = true)

    /** Moves by itself and never reaches the engine; ends as soon as something cancels it. */
    private suspend fun runDemoDownload() {
        val total = 1_310_000_000L
        val running = demoGame().copy(
            status = JobStatus.RUNNING, phase = JobPhase.BAIXANDO, depotsDone = 1, depotsTotal = 2, bytesTotal = total,
        )
        val waiting = listOf("1002300" to "Fear & Hunger", "413150" to "Stardew Valley").map { (appId, name) ->
            buildJob("$appId.zip", JobSource.RECENT_ZIP, displayNameOverride = name, appIdOverride = appId, demo = true)
        }
        _state.update { it.copy(jobs = listOf(running) + waiting, lastFinished = null) }
        for (step in 100..970) {
            val done = total * step / 1000
            _state.update { st ->
                st.copy(jobs = st.jobs.map { if (it.id == running.id) it.copy(progress = step / 1000f, bytesDone = done, speedBps = 11_700_000L) else it })
            }
            delay(400)
            if (_state.value.activeJob?.id != running.id) return
        }
    }

    private fun setDemoFinished(done: Boolean) {
        val base = demoGame()
        val now = System.currentTimeMillis()
        val finished = if (done) {
            base.copy(
                status = JobStatus.DONE,
                phase = JobPhase.CONCLUIDO,
                progress = 1f,
                bytesDone = 4_800_000_000L,
                bytesTotal = 4_800_000_000L,
                detail = tr("Ready to play", "Pronto para jogar"),
                // A folder that exists: a finished game without its folder leaves the screen.
                destination = _state.value.settings.destination,
                depotsDone = 4,
                depotsTotal = 4,
                elapsedMs = 134_000L,
                goldbergApplied = false,
                steamlessApplied = false,
            )
        } else {
            base.copy(
                status = JobStatus.FAILED,
                phase = JobPhase.FALHOU,
                progress = 0.36f,
                bytesDone = 1_728_000_000L,
                bytesTotal = 4_800_000_000L,
                detail = EngineCopy.contentProgress(2, 4),
                depotsDone = 1,
                depotsTotal = 4,
                elapsedMs = 18_000L,
                errorTitle = tr("Couldn't download the content", "Falha ao baixar o conteúdo"),
                errorMessage = EngineCopy.noConnection(),
                errorCode = "CONNECTION_TIMEOUT",
            )
        }
        if (logBuffer.isEmpty) {
            val stamp = now - 60_000
            if (done) {
                appendDemoLog(stamp, "core.process", LogLevel.INFO, "Iniciando 367520.zip")
                appendDemoLog(stamp + 800, "core.zip", LogLevel.INFO, tr("Zip read · AppID 367520", "Zip lido · AppID 367520") + " · ${EngineCopy.contentCount(4)}")
                appendDemoLog(stamp + 2600, "core.depot", LogLevel.INFO, tr("Checking content 367521", "Verificando conteúdo 367521"))
                appendDemoLog(stamp + 3600, "core.depot", LogLevel.OK, tr("Downloading content 1 of 4", "Baixando conteúdo 1 de 4"))
                appendDemoLog(stamp + 60000, "core.depot", LogLevel.OK, tr("Download complete · 4.8 GB", "Download concluído · 4,8 GB"))
                appendDemoLog(stamp + 90000, "core.steamless", LogLevel.INFO, tr("Nothing to prepare in this game", "Nada para preparar neste jogo"))
                appendDemoLog(stamp + 93000, "core.goldberg", LogLevel.INFO, EngineCopy.nothingExtra())
                appendDemoLog(stamp + 96000, "core.process", LogLevel.OK, "Pronto para jogar: Hollow Knight")
                appendDemoLog(stamp + 97000, "core.process", LogLevel.OK, "Salvo em ${_state.value.settings.destination}/Hollow Knight")
            } else {
                appendDemoLog(stamp, "core.process", LogLevel.INFO, "Iniciando 367520.zip")
                appendDemoLog(stamp + 900, "core.zip", LogLevel.INFO, tr("Zip read · AppID 367520", "Zip lido · AppID 367520") + " · ${EngineCopy.contentCount(4)}")
                appendDemoLog(stamp + 3000, "core.depot", LogLevel.INFO, tr("Checking content 367521", "Verificando conteúdo 367521"))
                appendDemoLog(stamp + 4200, "core.depot", LogLevel.OK, tr("Downloading content 1 of 4", "Baixando conteúdo 1 de 4"))
                appendDemoLog(stamp + 14000, "core.depot", LogLevel.WARN, tr("The connection failed. Trying again", "A conexão falhou. Tentando de novo"))
                appendDemoLog(stamp + 17500, "core.depot", LogLevel.ERROR, "CONNECTION_TIMEOUT")
                appendDemoLog(stamp + 18000, "core.process", LogLevel.ERROR, tr("Couldn't download the content", "Falha ao baixar o conteúdo") + ": ${EngineCopy.noConnection()} (CONNECTION_TIMEOUT)")
            }
        }
        _state.update { st -> st.copy(lastFinished = finished) }
    }

    private fun appendDemoLog(millis: Long, module: String, level: LogLevel, message: String) {
        val line = LogLine(id = ++logSeq, time = nowTime(millis), module = EngineCopy.module(module), level = level, message = message)
        logBuffer.append(line)
    }
}

/** ViewModel wrapper so the controller survives configuration changes (single-Activity app). */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    /**
     * Controller compartilhado do processo (ver [AccelaRuntime.shared]): NÃO é destruído no
     * `onCleared` da Activity para que o download em primeiro plano (FGS) continue ao ir para
     * segundo plano / remover a tarefa dos recentes. O processo é encerrado pelo sistema quando
     * não há mais serviço/atividade; a limpeza de recursos fica com o próprio SO.
     */
    val controller: AppController = AccelaRuntime.shared(app)
}
