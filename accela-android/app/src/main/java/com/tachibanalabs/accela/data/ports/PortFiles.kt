package com.tachibanalabs.accela.data.ports

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Not enough room for the files an Android version needs. */
class PortSpaceException(val missing: Long) : IOException("Needs $missing more bytes")

/** The game's files aren't the ones the version asks for. */
class PortFilesMissingException(what: String) : IOException("Not in the game folder: $what")

/** Gets a downloaded game ready for its Android version. Everything here blocks. */
object PortFiles {
    private const val OWN_DIR = ".accela"
    private const val MARGIN = 64L * 1024 * 1024

    /** Copies ACCELA has to make before the app can use the game. The other ways only need an answer in the app. */
    fun makesFiles(take: PortTake?): Boolean = take?.how == PortHandover.ZIP || take?.how == PortHandover.PLACE

    fun zipOf(gameDir: File): File = File(gameDir, "${gameDir.name}.zip")

    /** The file (or the .zip) the app asks for; null when it takes a folder or the file isn't there. */
    fun fileFor(gameDir: File, take: PortTake): File? = when (take.how) {
        PortHandover.ZIP -> zipOf(gameDir).takeIf { it.isFile }
        PortHandover.FILE -> take.what.firstNotNullOfOrNull { name -> gameFiles(gameDir).firstOrNull { it.name.equals(name, ignoreCase = true) } }
        else -> null
    }

    /** What [prepare] made is still there. */
    fun isInPlace(gameDir: File, storageRoot: File, take: PortTake): Boolean = when (take.how) {
        PortHandover.ZIP -> zipOf(gameDir).isFile
        PortHandover.PLACE -> hasFiles(File(storageRoot, take.to.orEmpty()))
        else -> true
    }

    fun hasFiles(dir: File): Boolean = dir.isDirectory && dir.walkTopDown().any { it.isFile }

    /**
     * Makes the .zip, or copies the files to where the app looks for them. [active] false stops it; a
     * .zip left halfway is removed, and files already copied are not copied again.
     */
    fun prepare(
        gameDir: File,
        storageRoot: File,
        take: PortTake,
        active: () -> Boolean = { true },
        free: (File) -> Long = File::getUsableSpace,
        onProgress: (Float) -> Unit = {},
    ) {
        when (take.how) {
            PortHandover.ZIP -> zip(gameDir, chosen(gameDir, take), active, free, onProgress)
            PortHandover.PLACE -> place(gameDir, File(storageRoot, take.to.orEmpty()), chosen(gameDir, take), active, free, onProgress)
            else -> Unit
        }
    }

    private fun chosen(gameDir: File, take: PortTake): List<File> {
        val patterns = take.what.map(::glob)
        return gameFiles(gameDir)
            .filter { f -> patterns.isEmpty() || f.relativeTo(gameDir).invariantSeparatorsPath.let { path -> patterns.any { it.matches(path) } } }
            .toList()
            .ifEmpty { throw PortFilesMissingException(take.what.joinToString()) }
    }

    /** The game, without what ACCELA keeps or makes in its folder. */
    private fun gameFiles(gameDir: File): Sequence<File> {
        val zip = zipOf(gameDir)
        return gameDir.walkTopDown()
            .onEnter { it.parentFile != gameDir || (it.name != OWN_DIR && it.name != ".DepotDownloader") }
            .filter { it.isFile && it != zip && it.name != "${zip.name}.part" }
    }

    /** `**` crosses folders and `*` doesn't. Windows games don't care about case, so neither does this. */
    internal fun glob(pattern: String): Regex = pattern.split("**").joinToString(".*") { part ->
        part.split("*").joinToString("[^/]*") { if (it.isEmpty()) "" else Regex.escape(it) }
    }.toRegex(RegexOption.IGNORE_CASE)

    private fun zip(gameDir: File, files: List<File>, active: () -> Boolean, free: (File) -> Long, onProgress: (Float) -> Unit) {
        val total = files.sumOf { it.length() }
        val target = zipOf(gameDir)
        val part = File(gameDir, "${target.name}.part")
        part.delete()
        requireSpace(total, free(gameDir))
        var ended = false
        try {
            val steps = Steps(total, active, onProgress)
            ZipOutputStream(FileOutputStream(part).buffered(BUFFER)).use { out ->
                // Game files are packed already: squeezing them again takes minutes and saves nothing.
                out.setLevel(Deflater.NO_COMPRESSION)
                files.forEach { file ->
                    out.putNextEntry(ZipEntry(file.relativeTo(gameDir).invariantSeparatorsPath))
                    steps.copy(file, out::write)
                    out.closeEntry()
                }
            }
            target.delete()
            if (!part.renameTo(target)) throw IOException("Cannot save ${target.path}")
            ended = true
        } finally {
            if (!ended) part.delete()
        }
    }

    private fun place(gameDir: File, target: File, files: List<File>, active: () -> Boolean, free: (File) -> Long, onProgress: (Float) -> Unit) {
        val todo = files.map { it to File(target, it.relativeTo(gameDir).invariantSeparatorsPath) }
            .filter { (from, to) -> !to.isFile || to.length() != from.length() }
        val total = todo.sumOf { (from, _) -> from.length() }
        if (!target.isDirectory && !target.mkdirs()) throw IOException("Cannot create ${target.path}")
        requireSpace(total, free(target))
        val steps = Steps(total, active, onProgress)
        todo.forEach { (from, to) ->
            to.parentFile?.mkdirs()
            val part = File(to.path + ".part")
            var ended = false
            try {
                FileOutputStream(part).use { out -> steps.copy(from, out::write) }
                to.delete()
                if (!part.renameTo(to)) throw IOException("Cannot save ${to.path}")
                ended = true
            } finally {
                if (!ended) part.delete()
            }
        }
    }

    private fun requireSpace(needed: Long, free: Long) {
        val missing = needed + MARGIN - free
        if (missing > 0) throw PortSpaceException(missing)
    }

    private class Steps(private val total: Long, private val active: () -> Boolean, private val onProgress: (Float) -> Unit) {
        private val buffer = ByteArray(BUFFER)
        private var done = 0L

        fun copy(from: File, write: (ByteArray, Int, Int) -> Unit) = from.inputStream().use { input ->
            while (true) {
                if (!active()) throw IOException("Stopped")
                val read = input.read(buffer)
                if (read < 0) break
                write(buffer, 0, read)
                done += read
                if (total > 0) onProgress((done.toFloat() / total).coerceAtMost(1f))
            }
        }
    }

    private const val BUFFER = 256 * 1024
}
