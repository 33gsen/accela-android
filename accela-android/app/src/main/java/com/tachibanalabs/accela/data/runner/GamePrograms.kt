package com.tachibanalabs.accela.data.runner

import com.tachibanalabs.accela.util.StoragePaths
import java.io.File
import java.net.URLEncoder

/** The Windows programs of a downloaded game (reads folders, never the files). */
object GamePrograms {
    private const val MAX_DEPTH = 5
    private const val MAX_FOLDERS = 400

    private val junkFolder = Regex("(?i)^(\\..*|_?commonredist.*|.*redist.*|directx|dotnet.*|support|__installer)$")
    private val junkName = Regex("(?i)^(unins|setup|vc_?redist|dxsetup|dxwebsetup|dotnet|directx|easyanticheat|battleye).*|.*(redist|prereq|installer|uninstall|crash|launchhelper).*")

    /**
     * The program that most likely is the game: the biggest one that is not an installer or a crash
     * reporter, or null. A launcher that receives it only needs to recognise the game's folder.
     */
    fun find(path: String): File? = programs(path).maxByOrNull { it.length() }

    /** The game's program when there is only one, by its path inside the folder; null when a person has to choose. */
    fun only(path: String): String? = programs(path).singleOrNull()?.relativeTo(File(path))?.invariantSeparatorsPath

    /** Every program that is not an installer or a crash reporter, closest to the folder first. */
    private fun programs(path: String): List<File> {
        val root = File(path).takeIf { path.isNotBlank() && it.isDirectory } ?: return emptyList()
        val found = mutableListOf<File>()
        var level = listOf(root)
        var seen = 0
        repeat(MAX_DEPTH) {
            val next = mutableListOf<File>()
            for (dir in level) {
                if (seen++ >= MAX_FOLDERS) return found
                for (file in dir.listFiles().orEmpty()) {
                    if (file.isDirectory) {
                        if (!junkFolder.matches(file.name)) next += file
                    } else if (file.extension.equals("exe", ignoreCase = true) && !junkName.matches(file.nameWithoutExtension)) {
                        found += file
                    }
                }
            }
            level = next
        }
        return found
    }

    /** [file] as Android's Files app names it, or null when it is not in a volume. */
    fun documentLink(file: File): String? = StoragePaths.documentId(file.path)?.let {
        "content://com.android.externalstorage.documents/document/" + URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }
}
