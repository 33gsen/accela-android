package com.tachibanalabs.accela.data

import java.io.File

/**
 * What a game folder says about its compatibility files. Looks at names only and stops at the first
 * kept original, so it is cheap enough to run on every Library scan.
 */
data class CompatibilityProbe(
    /** The compatible files are in place. */
    val applied: Boolean,
    /** The originals are kept next to them, so it can be undone. */
    val reversible: Boolean,
    /** The game has a file that can be swapped. Without one there is nothing to fix. */
    val fixable: Boolean,
) {
    companion object {
        /** Unreal games keep theirs seven folders down (`Engine/Binaries/ThirdParty/Steamworks/…`). */
        private const val MAX_DEPTH = 14
        private val API_FILES = setOf("steam_api.dll", "steam_api64.dll", "libsteam_api.so", "libsteam_api64.so")
        private val SKIP = setOf(".accela", ".depotdownloader")

        fun of(gameDir: File): CompatibilityProbe {
            var settings = false
            var fixable = false

            /** True once an original is found: nothing else can change the answer. */
            fun walk(dir: File, depth: Int): Boolean {
                val entries = runCatching { dir.listFiles() }.getOrNull() ?: return false
                val folders = ArrayList<File>()
                for (entry in entries) {
                    val name = entry.name.lowercase()
                    when {
                        name.endsWith(".dll.valve") || name.endsWith(".so.valve") -> return true
                        name in API_FILES -> fixable = true
                        name == "steam_interfaces.txt" -> settings = true
                        !entry.isDirectory || name in SKIP -> Unit
                        // `steam_appid.txt` proves nothing: some games ship their own.
                        name == "steam_settings" -> settings = true
                        else -> folders += entry
                    }
                }
                return depth < MAX_DEPTH && folders.any { walk(it, depth + 1) }
            }

            val kept = walk(gameDir, 0)
            return CompatibilityProbe(applied = kept || settings, reversible = kept, fixable = kept || fixable)
        }
    }
}
