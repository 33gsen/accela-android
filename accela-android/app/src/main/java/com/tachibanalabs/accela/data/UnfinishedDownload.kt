package com.tachibanalabs.accela.data

import java.io.File
import java.util.zip.Inflater

/**
 * Marks a game folder created by a download that hasn't ended well yet.
 *
 * Every other sign is ambiguous: the files are there from the first second, and a folder without
 * `meta.json` may be a game the user copied. The mark is an empty *folder* because the downloader
 * looks for files in the destination to tell a fresh download from a resumed one.
 */
object UnfinishedDownload {
    private const val MARK = ".accela/downloading"

    fun mark(gameDir: File): Boolean = runCatching { File(gameDir, MARK).let { it.isDirectory || it.mkdirs() } }.getOrDefault(false)

    fun clear(gameDir: File) {
        runCatching { File(gameDir, MARK).delete() }
    }

    /**
     * This folder was created by a download that never ended, so it holds nothing of the user's and
     * the next download may remove it. A saved `meta.json` is only written at the end, so it settles
     * the question.
     */
    fun isMarked(gameDir: File): Boolean = File(gameDir, MARK).isDirectory && !isSaved(gameDir)

    /**
     * What is in the folder isn't a whole game. Besides the marked ones, those left by versions that
     * didn't mark them: the downloader writes down each part as "not installed" before touching it.
     * Enough to say it on the card, never to remove the folder: it may have been there before.
     */
    fun isUnfinished(gameDir: File): Boolean =
        !isSaved(gameDir) && (File(gameDir, MARK).isDirectory || wasInterrupted(File(gameDir, DOWNLOADER_STATE)))

    private fun isSaved(gameDir: File): Boolean = File(gameDir, ".accela/meta.json").isFile

    private fun wasInterrupted(state: File): Boolean = runCatching {
        state.isFile && state.length() in 1..MAX_STATE && hasMissingPart(inflate(state.readBytes()))
    }.getOrDefault(false)

    private fun inflate(packed: ByteArray): ByteArray {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(packed)
            val out = ByteArray(MAX_STATE.toInt())
            out.copyOf(inflater.inflate(out))
        } finally {
            inflater.end()
        }
    }

    /** Protobuf: field 1 is a list of (1: part, 2: version installed, all ones while there is none). */
    private fun hasMissingPart(data: ByteArray): Boolean {
        var at = 0
        fun varint(): Long {
            var value = 0L
            var shift = 0
            while (shift < 64) {
                val b = data[at++].toInt()
                value = value or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return value
                shift += 7
            }
            error("bad varint")
        }
        while (at < data.size) {
            if (varint() != PART) return false
            val end = varint().toInt() + at
            while (at < end) {
                val field = varint()
                val value = varint()
                if (field == PART_VERSION && value == NOT_INSTALLED) return true
            }
        }
        return false
    }

    private const val DOWNLOADER_STATE = ".DepotDownloader/depot.config"
    private const val MAX_STATE = 64L * 1024
    private const val PART = 10L
    private const val PART_VERSION = 16L
    private const val NOT_INSTALLED = -1L
}
