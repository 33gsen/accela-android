package com.tachibanalabs.accela.ui.state

import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/** How often a running download may move the numbers on screen. Bars animate between two ticks. */
internal const val ENGINE_TICK_MS = 250L

/** Nothing new for this long: the last speed is no longer true. A slow connection still brings a piece more often. */
internal const val ENGINE_STALL_MS = 10_000L

/**
 * Thins out the engine's progress ticks. The engine reports per chunk; every tick rebuilds the app
 * state and what both screens draw from it.
 *
 * - The first tick passes at once; the ones right behind it are merged into the newest, which is
 *   delivered when [everyMs] is over. The last tick is never lost.
 * - Phase changes, results and failures pass immediately, after any tick still waiting, so they are
 *   never overwritten by an older number.
 * - The engine goes silent when the connection stops. After [stallMs] without a new byte the speed
 *   falls to 0, and stays there until bytes come again.
 * - Log lines pass immediately and don't flush the waiting tick (they only go to the console).
 */
internal fun Flow<EngineEvent>.coalesceTicks(everyMs: Long = ENGINE_TICK_MS, stallMs: Long = ENGINE_STALL_MS): Flow<EngineEvent> = flow {
    coroutineScope {
        val events = this@coalesceTicks.produceIn(this)
        var last: EngineEvent? = null
        var held: EngineEvent? = null
        var window: Job? = null
        var open = true
        var moved: EngineEvent.Progress? = null
        var stall: Job? = null
        var stalled = false
        while (open) {
            var arrived: EngineEvent? = null
            var windowOver = false
            var silent = false
            select<Unit> {
                // First on purpose: select prefers it, so a flood of events can't starve the timer.
                window?.onJoin { windowOver = true }
                stall?.onJoin { silent = true }
                events.onReceiveCatching { result ->
                    arrived = result.getOrNull()
                    if (result.isClosed) {
                        result.exceptionOrNull()?.let { throw it }
                        open = false
                    }
                }
            }
            if (windowOver) {
                window = null
                held?.let {
                    held = null
                    emit(it)
                    window = launch { delay(everyMs) }
                }
                continue
            }
            if (silent) {
                stall = null
                stalled = true
                moved?.let { emit(it.copy(speedBps = 0L, detail = null, depotsDone = null, depotsTotal = null)) }
                continue
            }
            var event = arrived ?: continue
            if (event is EngineEvent.Log) {
                emit(event)
                continue
            }
            if (event is EngineEvent.Progress) {
                if (event.bytesDone != moved?.bytesDone) {
                    stalled = false
                    stall?.cancel()
                    stall = if (event.speedBps > 0L) launch { delay(stallMs) } else null
                }
                moved = event
                if (stalled) event = event.copy(speedBps = 0L)
            } else if ((event as? EngineEvent.Phase)?.phase != JobPhase.BAIXANDO) {
                stall?.cancel()
                stall = null
            }
            if (window != null && sameTick(last, event)) {
                held = merge(held, event)
                last = event
                continue
            }
            held?.let { emit(it) }
            held = null
            window?.cancel()
            emit(event)
            last = event
            window = if (event.isTick) launch { delay(everyMs) } else null
        }
        window?.cancel()
        stall?.cancel()
        held?.let { emit(it) }
    }
}

private val EngineEvent.isTick: Boolean get() = this is EngineEvent.Progress || this is EngineEvent.Phase

/** Both say the same thing with newer numbers (a new phase is news, not a tick). */
private fun sameTick(before: EngineEvent?, now: EngineEvent): Boolean = when (now) {
    is EngineEvent.Progress -> before is EngineEvent.Progress
    is EngineEvent.Phase -> before is EngineEvent.Phase && before.phase == now.phase
    else -> false
}

/** A null field of a progress tick means "unchanged": keep what the skipped tick had to say. */
private fun merge(skipped: EngineEvent?, now: EngineEvent): EngineEvent =
    if (skipped is EngineEvent.Progress && now is EngineEvent.Progress) {
        now.copy(
            detail = now.detail ?: skipped.detail,
            depotsDone = now.depotsDone ?: skipped.depotsDone,
            depotsTotal = now.depotsTotal ?: skipped.depotsTotal,
        )
    } else {
        now
    }
