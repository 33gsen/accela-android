package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.state.communityOfJob
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.ui.library.LibraryUpdates
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.ports.port
import com.tachibanalabs.accela.ui.ports.portFor
import com.tachibanalabs.accela.ui.ports.portOf
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.CommunityActions
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.state.EngineInfo
import com.tachibanalabs.accela.ui.state.GameUpdateRow
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.state.HubcapUiState
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.LibraryInstallIndex
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.communityOf
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.StatusTone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Lightweight bridge between the secondary screens and the Palco, without duplicating the app
 * state: the Biblioteca calls [focusGame] when the user taps a game and the depot selection calls
 * [showDepotSelection] while it is open. [rememberPalcoState] combines those hints with the
 * official `AppUiState` so the Palco can show DEPOTS/LIBRARY modes on top of the same source of
 * truth.
 */
/** A game picked on the main display. Every tap is another arrival, also of the same game. */
class PalcoArrival(val gameKey: String?)

object PalcoBridge {
    /** Game currently focused in the Biblioteca (null when none / after leaving the screen). */
    val libraryFocus = MutableStateFlow<PalcoLibraryFocus?>(null)

    /** Depot selection currently awaiting confirmation (null when the sheet is closed). */
    val depotSelection = MutableStateFlow<PalcoDepotSelection?>(null)

    /** Search result currently focused in Hubcap (null when none / after leaving the screen). */
    val hubcapFocus = MutableStateFlow<PalcoHubcapFocus?>(null)

    /**
     * Home is the main display's tab. While something downloads it shows the game (art, name, genres,
     * what comes next), so the second screen keeps to the download: the two never say the same thing.
     */
    val homeOnTop = MutableStateFlow(false)

    /** The game picked on the main display just now: its page fills in on the second screen. */
    val arrival = MutableStateFlow<PalcoArrival?>(null)

    fun focusGame(focus: PalcoLibraryFocus?) {
        libraryFocus.value = focus
    }

    fun clearGameFocus() {
        libraryFocus.value = null
    }

    fun showDepotSelection(selection: PalcoDepotSelection?) {
        depotSelection.value = selection
    }

    fun clearDepotSelection() {
        depotSelection.value = null
    }

    fun focusHubcap(focus: PalcoHubcapFocus?) {
        hubcapFocus.value = focus
    }

    fun clearHubcapFocus() {
        hubcapFocus.value = null
    }
}

/** What the page of a game with Android versions can ask for. */
enum class PortAction { MAIN, VERSIONS, PAGE, UPDATE, CANCEL }

/**
 * Actions the Companion (second screen) can trigger. The app shell wires these to the same
 * controller methods used by the main screen, so touching the companion is just another way of
 * driving the same session — never a parallel state.
 */
object PalcoActions {
    var onCancelJob: () -> Unit = {}
    var onRetryLast: () -> Unit = {}
    var onDismissResult: () -> Unit = {}
    var onDownloadHubcap: (PalcoHubcapFocus) -> Unit = {}

    /** Opens the game in the installed runner, or asks which one on the main display. */
    var onOpenGame: (PalcoLibraryFocus) -> Unit = {}

    /** Update flow of the installed game at `path` (start, retry, cancel, verify, settings). */
    var onUpdateGame: (path: String, action: UpdateAction) -> Unit = { _, _ -> }
    /** The DLC of the installed game at `path`, on the main display. */
    var onDlc: (path: String) -> Unit = {}
    /** The Android versions of the game on screen. */
    var onPortSide: (appId: String, android: Boolean) -> Unit = { _, _ -> }
    var onPort: (appId: String, action: PortAction) -> Unit = { _, _ -> }

    /** The page of this game is open: what there is to know before its download is asked now. */
    var onLook: (appId: String?) -> Unit = {}

    /** Games whose version was just chosen: their page goes on with the download. */
    var portConfirmed: Flow<String> = emptyFlow()
    var onOpenLibrary: () -> Unit = {}
    var onOpenHubcap: () -> Unit = {}
    var onOpenConsole: () -> Unit = {}
    var onOpenStatus: () -> Unit = {}

    /** Community data (EmuReady): load, filter, configuration, links. */
    var community: CommunityActions = CommunityActions.None
}

/** [focus] with everything ACCELA knows about the game: its installed copy, its Android versions, what protects it. */
internal fun AppUiState.withDetails(focus: PalcoHubcapFocus): PalcoHubcapFocus = withVersion(focus).copy(
    port = portOf(focus.appId, focus.fromSearch),
    protection = protection.of(focus.appId),
    asking = protection.isAsking(focus.appId) || dlc.isAsking(focus.appId),
)

/**
 * Maps the official [AppUiState] (owned by `ui/state`) into the Palco's view state.
 *
 * `PalcoUiState` is intentionally a *view model*: it only carries what the second screen renders
 * (mode, titlebar strings, ring metrics, logs tail, mini-stats). Keeping the mapping here means
 * the Palco never becomes a second source of truth.
 *
 * Precedence of modes:
 * 1. depot selection open → `DEPOTS` (the user is choosing what to download on screen 1);
 * 2. a job running → `PROCESSING` (a new download always takes the Palco back from library/depots);
 * 3. a game focused in the Biblioteca → `LIBRARY`;
 * 4. last job failed → `ERROR`, last job done → `SUCCESS`;
 * 5. otherwise → `IDLE`.
 */
fun AppUiState.toPalcoUiState(
    libraryFocus: PalcoLibraryFocus? = PalcoBridge.libraryFocus.value,
    depotSelection: PalcoDepotSelection? = PalcoBridge.depotSelection.value,
    hubcapFocus: PalcoHubcapFocus? = PalcoBridge.hubcapFocus.value,
): PalcoUiState {
    val page = hubcapFocus?.let(::withDetails)
    val active: QueueJob? = activeJob
    val last: QueueJob? = lastFinished
    val mode: PalcoMode = when {
        depotSelection != null -> PalcoMode.DEPOTS
        active != null -> PalcoMode.PROCESSING
        libraryFocus != null -> PalcoMode.LIBRARY
        hubcapFocus != null -> PalcoMode.LIBRARY // companion checks hubcapFocus for its own layout
        last?.status == JobStatus.FAILED -> PalcoMode.ERROR
        last?.status == JobStatus.DONE -> PalcoMode.SUCCESS
        else -> PalcoMode.IDLE
    }

    val processing: PalcoProcessing? = active?.let { job ->
        job.toPalcoProcessing(nextFileName = queuedJobs.firstOrNull()?.fileName, queueCount = jobs.size)
            .copy(
                // An update keeps what the installed game already has for preparation. Compatibility
                // is always part of the pipeline now.
                // An Android version takes the files as they are, unless it says otherwise.
                steamlessPlanned = job.update?.keepSteamless == true || (job.port?.clean ?: settings.runSteamless) && job.system == GameSystem.WINDOWS,
                goldbergPlanned = job.system == GameSystem.WINDOWS,
            )
    }
    val phase = processing?.phase
    val progress = processing?.progress

    val stats = PalcoStats(
        libraryGames = library.count,
        libraryBytes = library.totalBytes,
        lastGameName = (last?.displayName?.takeIf { it.isNotBlank() } ?: last?.fileName)
            ?: (active?.displayName?.takeIf { it.isNotBlank() }),
        lastGameReady = last?.status != JobStatus.FAILED,
        apiOnline = when (hubcap.account.status) {
            HubcapStatus.ONLINE -> true
            HubcapStatus.OFFLINE, HubcapStatus.CLOUDFLARE -> false
            else -> null
        },
        apiUsage = if (hubcap.account.dailyLimit > 0) "${hubcap.account.dailyUsage}/${hubcap.account.dailyLimit}" else null,
        needsKey = hubcap.account.status == HubcapStatus.NO_KEY || hubcap.account.status == HubcapStatus.KEY_REFUSED,
        engineOk = engine.palcoEngineOk(),
        engineDetail = engine.palcoEngineDetail(),
    )

    val success: PalcoSuccess? = last?.takeIf { it.status == JobStatus.DONE }?.let { job ->
        PalcoSuccess(
            gameName = job.displayName.ifBlank { job.fileName },
            appId = job.appId?.takeIf { it.isNotBlank() },
            zipName = job.fileName,
            sizeBytes = job.bytesTotal.takeIf { it > 0L } ?: job.totalBytes,
            depotsCount = job.depotsTotal,
            goldbergApplied = job.goldbergApplied,
            steamlessApplied = job.steamlessApplied,
            path = job.destination?.takeIf { it.isNotBlank() }
                ?: "${settings.destination.trimEnd('/')}/${job.displayName.ifBlank { job.fileName }}",
            updatedLabel = job.doneLabel.takeIf { job.isUpdate },
            port = job.port?.let { p -> ports.game(job.appId)?.versions?.firstOrNull { it.repo == p.repo } }?.let { port(job.appId!!, it) },
        )
    }

    val error: PalcoError? = last?.takeIf { it.status == JobStatus.FAILED }?.let { job ->
        PalcoError(
            title = job.errorTitle?.takeIf { it.isNotBlank() } ?: tr("Something left the Wired", "Algo saiu do Wired"),
            message = job.errorMessage?.takeIf { it.isNotBlank() }
                ?: tr(
                    "The job ${job.fileName} did not finish. Check the console on the main screen.",
                    "O job ${job.fileName} não terminou. Veja o console na tela principal.",
                ),
            technical = job.errorCode?.takeIf { it.isNotBlank() },
            hint = tr("Check the console on the main screen", "Veja o console na tela principal"),
            gameName = job.displayName.takeIf { it.isNotBlank() },
            appId = job.appId?.takeIf { it.isNotBlank() },
            stoppedAt = job.progress?.takeIf { it > 0f },
            isUpdate = job.readsAsUpdate,
        )
    }

    val footerStatus: String? = when (mode) {
        PalcoMode.PROCESSING -> progress?.let { formatPercent(it) } ?: phase?.label
        PalcoMode.PAUSED -> progress?.let { formatPercent(it) }
        PalcoMode.DEPOTS -> "SELECIONANDO"
        PalcoMode.LIBRARY -> "BIBLIOTECA"
        PalcoMode.SUCCESS -> "PRONTO"
        PalcoMode.ERROR -> "ERRO"
        PalcoMode.IDLE -> null
    }

    return PalcoUiState(
        mode = mode,
        jobCommunity = communityOfJob(),
        stats = stats,
        processing = processing,
        paused = null,
        queue = jobs.map { job ->
            PalcoQueueItem(
                fileName = job.fileName,
                gameName = job.displayName.takeIf { it.isNotBlank() },
                isActive = job.status == JobStatus.RUNNING,
            )
        },
        depots = depotSelection,
        libraryFocus = libraryFocus?.let(::withVersion),
        hubcapFocus = page,
        manifestFetch = hubcap.manifestFetch(),
        // Same precedence as the focus moments: the Library game first.
        community = when {
            libraryFocus != null -> communityOf(libraryFocus.appId).takeUnless { portFor(libraryFocus.path) != null }
            else -> communityOf(page?.appId).takeUnless { page?.onAndroid == true }
        },
        success = success,
        error = error,
        runners = runners.names,
        choosingRunner = runners.choosing,
        // No console on the second screen, so its lines are not forwarded: every engine log used to
        // produce a new state here and recompose the whole Companion during a download.
        footerStatus = footerStatus,
        displayLabel = displays.firstOrNull { it.isStageCandidate }?.name,
        themeMode = settings.themeModeEnum(),
        accent = settings.accentPreset(),
        pureBlack = settings.pureBlack,
        hapticsEnabled = settings.hapticsEnabled,
        gifsEnabled = settings.gifEnabled,
    )
}

/** A search result as a focus, with what Steam publishes about it (size, build, date). */
fun HubcapResult.toPalcoFocus(fromSearch: Boolean = true): PalcoHubcapFocus = PalcoHubcapFocus(
    appId = appId,
    name = name,
    sizeLabel = sizeLabel,
    headerUrl = headerUrl,
    downloaded = downloaded,
    manifestAvailable = manifestAvailable,
    version = PalcoGameVersion(latestBuild = buildId, latestAtSec = buildDateSec),
    fromSearch = fromSearch,
)

/** Adds the installed build and the live update state when the game is in the Library. */
fun AppUiState.withVersion(focus: PalcoHubcapFocus): PalcoHubcapFocus {
    if (!focus.downloaded) return focus
    val row = installedRow(focus.appId, focus.name) ?: return focus
    return focus.copy(version = versionOf(row, focus.version))
}

fun AppUiState.withVersion(game: PalcoLibraryFocus): PalcoLibraryFocus {
    val focus = if (portFor(game.path) != null) game.copy(forAndroid = true) else game
    val row = updates.rows.firstOrNull { it.game.path == focus.path } ?: return focus
    return focus.copy(version = versionOf(row, focus.version), dlc = updates.dlc(row.game.path))
}

/** The installed copy of a search result, matched the way "In library" is (AppID, then name). */
private fun AppUiState.installedRow(appId: String, name: String): GameUpdateRow? {
    val same = updates.rows.filter { it.game.appId == appId && it.game.system == GameSystem.WINDOWS }
    if (same.isNotEmpty()) return same.firstOrNull { it.version.available != null } ?: same.first()
    val key = LibraryInstallIndex.nameKey(name).ifEmpty { return null }
    return updates.rows.firstOrNull { it.game.appId == null && LibraryInstallIndex.nameKey(it.game.name) == key }
}

private fun AppUiState.versionOf(row: GameUpdateRow, known: PalcoGameVersion): PalcoGameVersion {
    val path = row.game.path
    val v = row.version
    // The date only makes sense next to the build it belongs to: both come from the same place.
    val fromCheck = v.latestBuild != null
    return PalcoGameVersion(
        installedBuild = v.installedBuild ?: known.installedBuild,
        latestBuild = if (fromCheck) v.latestBuild else known.latestBuild,
        latestAtSec = if (fromCheck) v.latestAtSec else known.latestAtSec,
        path = path,
        update = LibraryUpdates.from(this).view(path),
        waiting = updateJob(path)?.isQueued == true,
        held = updates.preparing?.let { it.path != path } == true,
    )
}

/** Hubcap manifest fetch → the focus CTA's view of it (Companion + embedded detail). */
fun HubcapUiState.manifestFetch(): PalcoManifestFetch? = FocusCtaPolicy.fetchOf(
    downloadingAppId = downloadingAppId,
    downloadFraction = downloadFraction,
    failureAppId = downloadFailureAppId,
    failureTitle = downloadFailure?.title,
    failureBody = downloadFailure?.body,
    failureKind = downloadFailure?.kind?.name,
)

private fun QueueJob.toPalcoProcessing(nextFileName: String?, queueCount: Int): PalcoProcessing {
    val phase = when (this.phase) {
        JobPhase.LENDO_ZIP -> PalcoPhase.ZIP
        JobPhase.BAIXANDO -> PalcoPhase.DEPOTS
        JobPhase.STEAMLESS -> PalcoPhase.STEAMLESS
        JobPhase.GOLDBERG -> PalcoPhase.GOLDBERG
        JobPhase.FINALIZANDO, JobPhase.CONCLUIDO -> PalcoPhase.DONE
        JobPhase.FALHOU -> PalcoPhase.DEPOTS
    }
    // Prefer the job's explicit progress; fall back to bytes when a download reports them.
    val fraction: Float? = progress ?: run {
        val total = bytesTotal.takeIf { it > 0L } ?: totalBytes.takeIf { it > 0L }
        if (total != null && total > 0L && bytesDone > 0L) (bytesDone.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
    }
    val filesLabel: String? = when {
        depotsTotal > 0 -> EngineCopy.contentOf(depotsDone.coerceAtMost(depotsTotal), depotsTotal)
        else -> null
    }
    val defaultDetail = when (phase) {
        PalcoPhase.ZIP -> "Lendo o zip"
        PalcoPhase.DEPOTS -> "Baixando conteúdo"
        PalcoPhase.STEAMLESS -> "Preparando o jogo"
        PalcoPhase.GOLDBERG -> "Aplicando compatibilidade"
        PalcoPhase.DONE -> "Finalizando"
    }
    return PalcoProcessing(
        fileName = fileName,
        gameName = displayName.takeIf { it.isNotBlank() },
        appId = appId?.takeIf { it.isNotBlank() },
        phase = phase,
        progress = fraction,
        bytesDone = bytesDone,
        bytesTotal = bytesTotal.takeIf { it > 0L } ?: totalBytes,
        speedBps = speedBps.takeIf { it > 0L },
        detail = detail.takeIf { it.isNotBlank() } ?: defaultDetail,
        filesDone = depotsDone.takeIf { depotsTotal > 0 },
        filesTotal = depotsTotal.takeIf { it > 0 },
        filesLabel = filesLabel,
        queueCount = queueCount.coerceAtLeast(1),
        nextFileName = nextFileName,
        updateLabel = updateLabel,
        dlcOnly = isDlcOnly,
    )
}

private fun EngineInfo.palcoEngineOk(): Boolean? = when {
    available -> true
    tone == StatusTone.ERROR -> false
    else -> null
}

private fun EngineInfo.palcoEngineDetail(): String? =
    if (available) label.takeIf { it.isNotBlank() } else null

/**
 * Combines the official [AppUiState] with the Palco bridge hints (library focus / depot selection)
 * into a `StateFlow<PalcoUiState>` for [PalcoHostEffect].
 *
 * ```kotlin
 * val palco = rememberPalcoController()
 * val palcoState = rememberPalcoState(appController.state)
 * PalcoHostEffect(palco, palcoState, enabled = appState.settings.secondScreenEnabled)
 * PalcoOverlay(palco)
 * ```
 */
@Composable
fun rememberPalcoState(appState: StateFlow<AppUiState>): StateFlow<PalcoUiState> {
    val scope = rememberCoroutineScope()
    return remember(appState, scope) {
        combine(
            appState,
            PalcoBridge.libraryFocus,
            PalcoBridge.depotSelection,
            PalcoBridge.hubcapFocus,
            PalcoBridge.homeOnTop,
        ) { state, focus, depots, hubcap, onTop -> state.toPalcoUiState(focus, depots, hubcap).copy(gameOnTop = onTop) }
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = appState.value.toPalcoUiState(),
            )
    }
}

/**
 * Demo timeline for previews and for testing the Palco visuals without the engine: cycles through
 * every Palco state (idle → processing 0..100% → success → depots → library → error → idle).
 * Not used by the production shell (which feeds `AppUiState` instead).
 */
fun palcoDemoSequence(): List<PalcoUiState> = buildList {
    add(PalcoDemo.idle())
    add(PalcoDemo.processing(progress = 0.18f, phase = PalcoPhase.ZIP).let { s ->
        s.copy(processing = s.processing?.copy(progress = null, speedBps = null, detail = "Lendo o zip"))
    })
    add(PalcoDemo.processing(progress = 0.42f, phase = PalcoPhase.DEPOTS))
    add(PalcoDemo.processing(progress = 0.87f, phase = PalcoPhase.DEPOTS))
    add(PalcoDemo.processing(progress = null, phase = PalcoPhase.STEAMLESS).let { s ->
        s.copy(processing = s.processing?.copy(progress = null, speedBps = null, detail = "Preparando o jogo"))
    })
    add(PalcoDemo.success())
    add(PalcoDemo.depots())
    add(PalcoDemo.library())
    add(PalcoDemo.error())
}
