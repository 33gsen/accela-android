package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.ports.PortSheetState
import com.tachibanalabs.accela.ui.ports.PortView
import com.tachibanalabs.accela.ui.ports.openablePort
import com.tachibanalabs.accela.ui.ports.portSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tachibanalabs.accela.ui.stage.StageDisplayInfo
import com.tachibanalabs.accela.ui.theme.StatusTone
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/*
 * What each surface reads from the app state.
 *
 * A download tick, a typed letter or a finished lookup changes AppUiState, and a composable that
 * takes the whole of it runs again for all of them. Each page collects its own slice instead: the
 * same type, with the parts it never shows blanked so they can't tell two states apart.
 *
 * Slices start from the real state and blank fields one by one: a field added to AppUiState later
 * reaches every screen (a redraw too many at worst) until someone decides otherwise. When a screen
 * starts reading a blanked field, remove it from its slice here.
 */

private val Blank = AppUiState()

/** Collects only [select] of this state, and only wakes the caller when that part changes. */
@Composable
fun <T, R> StateFlow<T>.collectSlice(select: (T) -> R): State<R> {
    val slice = remember(this) { map(select).distinctUntilChanged() }
    return slice.collectAsStateWithLifecycle(initialValue = remember(this) { select(value) })
}

/** The part of a job that isn't its moving numbers; [progress] is whatever precision is needed. */
internal fun QueueJob.still(progress: Float? = null): QueueJob =
    copy(progress = progress, bytesDone = 0L, speedBps = 0L, elapsedMs = 0L, detail = "")

/** Update jobs as a version line shows them: whole percents, no bytes. */
internal fun List<QueueJob>.versionJobs(): List<QueueJob> =
    filter { it.isUpdate && it.destinationOverride != null }
        .map { job -> job.still(progress = job.progress?.let(::wholePercent)) }

/** Rounded down; the nudge keeps an already whole percent whole (0.53f * 100 is 52.999996). */
private fun wholePercent(progress: Float): Float = (progress * 100 + 0.001f).toInt() / 100f

/** What the shell itself (theme, dock, overlays) needs. */
data class ShellState(
    val settings: AppSettings,
    val displaysKnown: Boolean,
    val stageDisplay: StageDisplayInfo?,
    val queueCount: Int,
    val statusTone: StatusTone,
    val runnerSheet: RunnerSheetState?,
    /** The Android version "Open in…" can offer beside the PC game apps. */
    val runnerPort: PortView?,
    val portSheet: PortSheetState?,
    /** The protected game someone is about to download. */
    val protectionWarning: ProtectionWarning?,
    /** The game whose DLC someone is choosing. One question at a time: the warning goes first. */
    val dlcQuestion: DlcQuestion?,
    /** Only which screen of the updater is open or waiting: its progress never reaches the shell. */
    val updateMoment: AppUpdateMoment?,
    val updateWaiting: AppUpdateMoment?,
    /** The open update can't be closed. */
    val updateStays: Boolean,
    val downloading: Boolean,
)

fun AppUiState.forShell() = ShellState(
    settings = settings,
    displaysKnown = displays.isNotEmpty(),
    stageDisplay = stageDisplay,
    queueCount = queueCount,
    statusTone = statusTone,
    runnerSheet = runners.sheet,
    runnerPort = runners.sheet?.game?.steamAppId?.let { openablePort(it.toString()) },
    portSheet = portSheet(),
    protectionWarning = protection.warnings.firstOrNull(),
    dlcQuestion = dlc.questions.firstOrNull().takeIf { protection.warnings.isEmpty() },
    updateMoment = appUpdate.moment,
    updateWaiting = appUpdate.waiting,
    updateStays = appUpdate.moment == AppUpdateMoment.UPDATE && !appUpdate.canPutOff(hasActive),
    downloading = hasActive,
)

/** Home: the queue, the running job and its result. */
fun AppUiState.forHome(): AppUiState = copy(
    closingJob = null,
    hubcap = Blank.hubcap.copy(account = hubcap.account),
    updates = Blank.updates,
    community = Blank.community,
    runners = Blank.runners,
    appUpdate = Blank.appUpdate,
    engine = Blank.engine,
    permission = Blank.permission,
    destination = Blank.destination,
    storageFreeBytes = null,
    storageTotalBytes = null,
)

/** Search: results, the open game's version line and its community data. Not the running download. */
fun AppUiState.forSearch(): AppUiState = copy(
    closingJob = null,
    jobs = jobs.versionJobs(),
    lastFinished = lastFinished?.takeIf { it.isUpdate },
    // The Android versions of a game look for the copies they use.
    library = Blank.library.copy(installed = library.installed),
    discover = Blank.discover,
    runners = Blank.runners,
    appUpdate = Blank.appUpdate,
    engine = Blank.engine,
    displays = Blank.displays,
    permission = Blank.permission,
    recentZip = null,
    destination = Blank.destination,
    storageFreeBytes = null,
    storageTotalBytes = null,
)

/** Settings: the account and the device. Of the queue, only whether something is running. */
fun AppUiState.forSettings(): AppUiState = copy(
    closingJob = null,
    jobs = listOfNotNull(activeJob?.still()),
    lastFinished = null,
    hubcap = Blank.hubcap.copy(
        account = hubcap.account,
        testState = hubcap.testState,
        testMessage = hubcap.testMessage,
    ),
    library = Blank.library,
    updates = Blank.updates,
    community = Blank.community,
    discover = Blank.discover,
    ports = Blank.ports,
    protection = Blank.protection,
    dlc = Blank.dlc,
    runners = Blank.runners,
    recentZip = null,
)

/** Status: everything about the device, the engine and the last job. */
fun AppUiState.forStatus(): AppUiState = copy(
    closingJob = null,
    hubcap = Blank.hubcap.copy(account = hubcap.account),
    updates = Blank.updates,
    community = Blank.community,
    discover = Blank.discover,
    ports = Blank.ports,
    protection = Blank.protection,
    dlc = Blank.dlc,
    runners = Blank.runners,
    appUpdate = Blank.appUpdate,
    recentZip = null,
)

/**
 * Two Home states that look the same from another tab: a job that only moved forward. Home follows
 * every tick while any of it is on screen and only real changes (new job, phase, result) otherwise.
 */
internal fun AppUiState.sameWhileHidden(other: AppUiState): Boolean =
    copy(jobs = jobs.map { it.still() }) == other.copy(jobs = other.jobs.map { it.still() })
