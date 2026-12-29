package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.delay

/**
 * Tells a card that is leaving from a card that refuses to be written.
 *
 * Android closes the files first and takes the folder away a moment later, so the engine fails with
 * "access denied" while the card still seems to be there.
 */
internal object CardRemoval {
    private const val STEP_MS = 250L
    private const val STEPS = 16

    /** Reasons that have nothing to do with the card leaving: no point in waiting for it. */
    private val UNRELATED = setOf("space", "filesize", "offline", "connection", "key")

    suspend fun explains(
        dest: String,
        cause: String?,
        isMissing: (String) -> Boolean = { StoragePaths.isVolumeMissing(it) },
        pause: suspend () -> Unit = { delay(STEP_MS) },
    ): Boolean {
        if (StoragePaths.removableRoot(dest) == null) return false
        if (isMissing(dest)) return true
        if (cause in UNRELATED) return false
        repeat(STEPS) {
            pause()
            if (isMissing(dest)) return true
        }
        return false
    }
}
