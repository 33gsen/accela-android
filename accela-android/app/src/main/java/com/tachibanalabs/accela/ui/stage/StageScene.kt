package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.data.StoreItem
import androidx.compose.runtime.Immutable
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.state.LibraryInstallIndex

/*
 * Companion scenes — the pure decisions behind the second screen (JVM-tested, no Compose UI):
 * which moment is on, what identifies it, how one scene turns into the next, which arrangement
 * fits the display, and the job/depot maths the moments draw.
 */

/** What the Companion is showing. */
internal enum class CompanionMoment {
    IDLE, HUBCAP, LIBRARY, PROCESSING, SUCCESS, ERROR, DEPOTS;

    val isFocus: Boolean get() = this == HUBCAP || this == LIBRARY
}

/**
 * Moment for a state. A moment is only ever picked when its data is really there, so no scene has
 * to fall back to another one while it is on screen.
 */
internal fun companionMomentOf(state: PalcoUiState): CompanionMoment = when {
    (state.mode == PalcoMode.PROCESSING || state.mode == PalcoMode.PAUSED) &&
        (state.processing ?: state.paused) != null -> CompanionMoment.PROCESSING
    state.mode == PalcoMode.DEPOTS && state.depots != null -> CompanionMoment.DEPOTS
    state.mode == PalcoMode.ERROR && state.error != null -> CompanionMoment.ERROR
    state.libraryFocus != null -> CompanionMoment.LIBRARY
    state.hubcapFocus != null -> CompanionMoment.HUBCAP
    state.mode == PalcoMode.SUCCESS && state.success != null -> CompanionMoment.SUCCESS
    else -> CompanionMoment.IDLE
}

/** Steam AppID behind a moment (cover, media, palette), or null (idle, plain zips). */
internal fun stageAppIdOf(state: PalcoUiState, moment: CompanionMoment): String? = when (moment) {
    CompanionMoment.HUBCAP -> state.hubcapFocus?.appId
    CompanionMoment.LIBRARY -> state.libraryFocus?.appId
    CompanionMoment.PROCESSING -> (state.processing ?: state.paused)?.appId
    CompanionMoment.SUCCESS -> state.success?.appId
    CompanionMoment.ERROR -> state.error?.appId
    CompanionMoment.DEPOTS -> state.depots?.appId
    CompanionMoment.IDLE -> null
}?.takeIf { it.isNotBlank() }

/** Game name shown by a moment (blank when idle). */
internal fun stageTitleOf(state: PalcoUiState, moment: CompanionMoment): String = when (moment) {
    CompanionMoment.HUBCAP -> state.hubcapFocus?.name
    CompanionMoment.LIBRARY -> state.libraryFocus?.gameName
    CompanionMoment.PROCESSING -> (state.processing ?: state.paused)?.let { p -> p.gameName?.takeIf { it.isNotBlank() } ?: p.fileName }
    CompanionMoment.SUCCESS -> state.success?.gameName
    CompanionMoment.ERROR -> state.error?.gameName
    CompanionMoment.DEPOTS -> state.depots?.gameName
    CompanionMoment.IDLE -> null
}.orEmpty()

/**
 * Identity of the *game* across moments: the same game keeps its key from focus → depots →
 * download → result, which is what lets its photo and title travel instead of being replaced.
 */
internal fun stageGameKey(appId: String?, name: String?): String? {
    val id = appId?.trim().orEmpty()
    if (id.isNotEmpty()) return "app:$id"
    return LibraryInstallIndex.nameKey(name).takeIf { it.isNotEmpty() }?.let { "name:$it" }
}

/**
 * Everything one scene draws, frozen. [androidx.compose.animation.AnimatedContent] keeps handing
 * the outgoing scene *its own* snapshot, so a scene that is leaving never re-reads the new state
 * (the old code did: focus and job screens flashed "Enter the Wired" while they faded out).
 */
@Immutable
internal data class CompanionScene(
    val moment: CompanionMoment,
    /** Scene identity (moment + game/job). Same id → updates in place; new id → transition. */
    val id: String,
    val gameKey: String?,
    val state: PalcoUiState,
    val media: GameMedia? = null,
    val mediaLoading: Boolean = false,
    val gallery: List<String> = emptyList(),
    val selectedIndex: Int = 0,
    /** Tags and standing cover, once Steam answers. */
    val store: StoreItem? = null,
)

/** Scene id. Jobs are identified by their zip (the AppID may only be discovered mid-job). */
internal fun stageSceneId(state: PalcoUiState, moment: CompanionMoment): String {
    val subject = when (moment) {
        CompanionMoment.IDLE -> ""
        CompanionMoment.PROCESSING -> (state.processing ?: state.paused)?.fileName.orEmpty()
        else -> stageGameKey(stageAppIdOf(state, moment), stageTitleOf(state, moment)).orEmpty()
    }
    return "$moment/$subject"
}

/** How one scene turns into the next. */
internal enum class StageMotionKind {
    /** The game goes away: its scene recedes and the resting face comes forward. */
    REST,

    /** Something arrives on the resting screen: it rises into place. */
    ARRIVE,

    /** Same game, next chapter (focus → depots → download → result): photo and title travel. */
    CONTINUE,

    /** Same kind of moment, another game: a short sideways page turn. */
    BROWSE,

    /** Different moment and different game. */
    SWITCH,
}

internal fun stageMotionOf(
    from: CompanionMoment,
    fromGame: String?,
    to: CompanionMoment,
    toGame: String?,
): StageMotionKind = when {
    to == CompanionMoment.IDLE -> StageMotionKind.REST
    from == CompanionMoment.IDLE -> StageMotionKind.ARRIVE
    from != to && fromGame != null && fromGame == toGame -> StageMotionKind.CONTINUE
    from == to -> StageMotionKind.BROWSE
    else -> StageMotionKind.SWITCH
}

// ---------------------------------------------------------------------------------------------
// Arrangement
// ---------------------------------------------------------------------------------------------

/** How a job/result/depots scene is composed for the space it gets. */
internal enum class StageArrangement {
    /** Near-square second screens (Thor Screen-2, either rotation): stacked full-width bands. */
    STAGE,

    /** Very wide or short (Thor main display, phone landscape): art beside the information. */
    PANORAMA,

    /** Phone portrait: one centred, scroll-safe column. */
    TALL,
}

internal fun stageArrangementOf(widthDp: Float, heightDp: Float): StageArrangement = when {
    widthDp >= heightDp * 1.6f || (widthDp >= 480f && heightDp < 300f) -> StageArrangement.PANORAMA
    widthDp < 400f || heightDp > widthDp * 1.35f -> StageArrangement.TALL
    else -> StageArrangement.STAGE
}

/**
 * Size of the photo in focus inside a [widthDp]×[heightDp] gallery that keeps [peekDp] of both
 * neighbours visible. It always takes the rest of the width, so exactly one photo is large (given
 * less, the carousel fills the gap with a second large one); the height grows up to [minAspect].
 */
internal fun heroPhotoSize(
    widthDp: Float,
    heightDp: Float,
    peekDp: Float,
    spacingDp: Float,
    minAspect: Float = 16f / 9f,
): Pair<Float, Float> {
    val available = (widthDp - (peekDp + spacingDp) * 2f).coerceAtLeast(1f)
    val height = minOf(heightDp, available / minAspect).coerceAtLeast(1f)
    return available to height
}

// ---------------------------------------------------------------------------------------------
// Job
// ---------------------------------------------------------------------------------------------

internal data class PhaseStep(val phase: PalcoPhase, val state: State) {
    enum class State { DONE, ACTIVE, PENDING }
}

/**
 * The job's pipeline as it will really run: post-processing steps the user switched off are left
 * out (unless the engine is in one right now).
 */
internal fun phaseSteps(current: PalcoPhase, steamless: Boolean, goldberg: Boolean): List<PhaseStep> =
    PalcoPhase.entries
        .filter {
            when (it) {
                PalcoPhase.STEAMLESS -> steamless || current == it
                PalcoPhase.GOLDBERG -> goldberg || current == it
                else -> true
            }
        }
        .map { phase ->
            PhaseStep(
                phase = phase,
                state = when {
                    phase.stepIndex < current.stepIndex -> PhaseStep.State.DONE
                    phase == current -> PhaseStep.State.ACTIVE
                    else -> PhaseStep.State.PENDING
                },
            )
        }

/** Seconds left at the current speed; null while there is nothing honest to say. */
internal fun etaSeconds(fraction: Float?, bytesTotal: Long, speedBps: Long?): Long? {
    if (fraction == null || fraction <= 0.01f || bytesTotal <= 0L || speedBps == null || speedBps <= 0L) return null
    return ((1.0 - fraction.coerceIn(0f, 1f)) * bytesTotal / speedBps).toLong().coerceAtLeast(0L)
}

/** "450 / 978 MB": the unit is said once when both sides share it, so it fits a small tile. */
internal fun progressBytesLabel(done: Long, total: Long): String {
    if (total <= 0L) return "—"
    if (done <= 0L) return fmtBytes(total)
    val d = fmtBytes(done)
    val t = fmtBytes(total)
    val dUnit = d.substringAfterLast(' ')
    return if (dUnit == t.substringAfterLast(' ')) "${d.substringBeforeLast(' ')} / $t" else "$d / $t"
}

/** The next thing in the queue (never the running job), or null. */
internal fun nextInQueue(queue: List<PalcoQueueItem>): String? =
    queue.firstOrNull { !it.isActive }?.let { it.gameName?.takeIf(String::isNotBlank) ?: it.fileName }

/** Second half of the "up next" line: how many more wait after it. */
internal fun waitingAfterNext(queue: List<PalcoQueueItem>): Int = (queue.count { !it.isActive } - 1).coerceAtLeast(0)

// ---------------------------------------------------------------------------------------------
// Depots
// ---------------------------------------------------------------------------------------------

/**
 * Share of the bar for each selected depot, proportional to its size, with a floor so a tiny depot
 * is still a visible piece. Always sums to 1; depots of unknown size split the bar evenly.
 */
internal fun depotShares(sizes: List<Long>, floor: Float = 0.04f): List<Float> {
    if (sizes.isEmpty()) return emptyList()
    val total = sizes.sumOf { it.coerceAtLeast(0L) }
    if (total <= 0L) return sizes.map { 1f / sizes.size }
    val min = minOf(floor, 1f / sizes.size)
    val raw = sizes.map { maxOf(min, (it.coerceAtLeast(0L).toDouble() / total).toFloat()) }
    val sum = raw.sum()
    return raw.map { it / sum }
}

/** True when the total leaves something out: part of the selection has no published size. */
internal fun depotTotalIsPartial(sizes: List<Long>): Boolean = sizes.any { it <= 0L } && sizes.any { it > 0L }

/** "2 of 4 content items" / "2 de 4 itens de conteúdo". */
internal fun depotCountLabel(selected: Int, total: Int): String = EngineCopy.contentOf(selected, total)
