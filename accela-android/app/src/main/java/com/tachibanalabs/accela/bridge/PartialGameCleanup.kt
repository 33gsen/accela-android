package com.tachibanalabs.accela.bridge

import java.io.File

/** Guard rails for deleting a half-downloaded game folder after a failed/cancelled job. */
object PartialGameCleanup {

    /**
     * True only when [dir] is a **direct child** of the destination [root] (never the root itself,
     * never something outside it, never a hidden/system folder) and is not a finished ACCELA game
     * (`.accela/meta.json`). Paths are compared canonically.
     */
    fun isSafeToRemove(dir: File, root: File): Boolean {
        val d = runCatching { dir.canonicalFile }.getOrNull() ?: return false
        val r = runCatching { root.canonicalFile }.getOrNull() ?: return false
        if (d == r) return false
        if (d.parentFile != r) return false
        if (d.name.isBlank() || d.name.startsWith(".")) return false
        if (File(d, ".accela/meta.json").isFile) return false
        return true
    }
}
