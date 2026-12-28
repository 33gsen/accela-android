package com.tachibanalabs.accela.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The console's lines, kept out of [AppUiState]: the engine can print dozens per second and only a
 * console on screen cares, so a line must not wake the rest of the app.
 *
 * Every line is stored at once ([snapshot] is always complete, for copy/share/export). [lines] is
 * what consoles draw: the first line shows immediately, a burst is published at most once every
 * [publishEveryMs], and the last line of a burst always arrives.
 */
class LogBuffer(
    private val scope: CoroutineScope,
    private val capacity: Int = CAPACITY,
    private val publishEveryMs: Long = PUBLISH_EVERY_MS,
) {
    private val lock = Any()
    private val stored = ArrayDeque<LogLine>()
    private var windowOpen = false
    private var behind = false

    private val _lines = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = _lines.asStateFlow()

    val isEmpty: Boolean get() = synchronized(lock) { stored.isEmpty() }

    fun snapshot(): List<LogLine> = synchronized(lock) { stored.toList() }

    fun append(line: LogLine) {
        val opensWindow = synchronized(lock) {
            stored.addLast(line)
            while (stored.size > capacity) stored.removeFirst()
            if (windowOpen) {
                behind = true
                false
            } else {
                windowOpen = true
                _lines.value = stored.toList()
                true
            }
        }
        if (opensWindow) scope.launch { publishWhileBusy() }
    }

    fun clear() = synchronized(lock) {
        stored.clear()
        behind = false
        _lines.value = emptyList()
    }

    private suspend fun publishWhileBusy() {
        while (true) {
            delay(publishEveryMs)
            synchronized(lock) {
                if (!behind) {
                    windowOpen = false
                    return
                }
                behind = false
                _lines.value = stored.toList()
            }
        }
    }

    private companion object {
        const val CAPACITY = 600
        const val PUBLISH_EVERY_MS = 100L
    }
}
