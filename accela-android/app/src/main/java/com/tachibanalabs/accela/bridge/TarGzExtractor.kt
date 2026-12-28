package com.tachibanalabs.accela.bridge

import java.io.BufferedInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.util.zip.GZIPInputStream

/**
 * Pure-JVM, hardlink-safe tar(.gz) extractor for the embedded engine payload.
 *
 * Why not `/system/bin/tar`: on ordinary Android phones the toybox tar fails on **hardlink**
 * entries inside app-private storage (`link()` → EACCES under SELinux, e.g.
 * `tar: can't link './rootfs/usr/bin/uncompress' -> './rootfs/usr/bin/gunzip': Permission denied`),
 * which aborts the whole extraction. This extractor never calls `link()`:
 *
 *  - regular files  → streamed to disk; execute bit restored from the header mode;
 *  - directories    → `mkdirs()`;
 *  - symlinks       → `Files.createSymbolicLink` (allowed in app data; the rootfs needs them);
 *  - **hardlinks**  → materialized as an independent **copy** of the target (or a symlink clone
 *                     when the target is itself a symlink); targets not yet seen are resolved in a
 *                     second pass at the end of the archive;
 *  - GNU long names (`L`/`K`), PAX headers (`x`/`g`, `path`/`linkpath`), ustar `prefix` and
 *    base-256 sizes are supported; device/fifo entries are skipped (not allowed/needed).
 *
 * Every entry is confined to [destDir] (no absolute paths, no `..`, no writing through a
 * symlinked parent that escapes the destination). No Android APIs, so it is JVM-unit-testable.
 */
object TarGzExtractor {

    class Result(val files: Int, val dirs: Int, val symlinks: Int, val hardlinks: Int, val skipped: Int)

    fun extractTarGz(input: InputStream, destDir: File): Result =
        GZIPInputStream(BufferedInputStream(input, 1 shl 16), 1 shl 16).use { extractTar(it, destDir) }

    fun extractTar(input: InputStream, destDir: File): Result {
        destDir.mkdirs()
        if (!destDir.isDirectory) throw IOException("Cannot create ${destDir.absolutePath}")
        val root = destDir.canonicalFile
        val header = ByteArray(BLOCK)
        val buf = ByteArray(1 shl 16)
        var files = 0; var dirs = 0; var symlinks = 0; var hardlinks = 0; var skipped = 0
        var pendingLongName: String? = null
        var pendingLongLink: String? = null
        var paxPath: String? = null
        var paxLink: String? = null
        var paxSize: Long? = null
        val deferredHardlinks = ArrayList<Triple<File, String, Int>>()
        val execFiles = ArrayList<File>()
        var zeroBlocks = 0

        while (true) {
            if (!readFully(input, header)) break // clean EOF without trailer: tolerate
            if (header.all { it.toInt() == 0 }) {
                zeroBlocks++
                if (zeroBlocks >= 2) break
                continue
            }
            zeroBlocks = 0
            verifyChecksum(header)

            val type = header[156].toInt().toChar()
            val headerSize = parseNumeric(header, 124, 12)
            val size = if (type in "LKxg") headerSize else paxSize ?: headerSize
            if (size < 0) throw IOException("Corrupt tar: negative size")

            when (type) {
                'L' -> { pendingLongName = readString(input, size, buf); continue }
                'K' -> { pendingLongLink = readString(input, size, buf); continue }
                'x', 'g' -> {
                    val pax = parsePax(readString(input, size, buf))
                    if (type == 'x') {
                        pax["path"]?.let { paxPath = it }
                        pax["linkpath"]?.let { paxLink = it }
                        pax["size"]?.toLongOrNull()?.let { paxSize = it }
                    } // 'g' (global) records carry no per-entry data we need
                    continue
                }
            }

            val name = paxPath ?: pendingLongName ?: run {
                val n = cString(header, 0, 100)
                val prefix = if (isUstar(header)) cString(header, 345, 155) else ""
                if (prefix.isNotEmpty()) "$prefix/$n" else n
            }
            val linkName = paxLink ?: pendingLongLink ?: cString(header, 157, 100)
            val mode = parseNumeric(header, 100, 8).toInt()
            pendingLongName = null; pendingLongLink = null
            paxPath = null; paxLink = null; paxSize = null

            val rel = normalize(name)
            if (rel == null) { // "./" (the archive root) or empty → nothing to create
                skip(input, padded(size), buf)
                continue
            }
            val target = safeResolve(root, rel)

            when (type) {
                '5' -> {
                    if (target.exists() && !target.isDirectory) deleteNoFollow(target)
                    target.mkdirs()
                    if (!target.isDirectory) throw IOException("Cannot create directory $rel")
                    dirs++
                    skip(input, padded(size), buf)
                }
                '2' -> {
                    prepareParent(root, target, rel)
                    deleteNoFollow(target)
                    Files.createSymbolicLink(target.toPath(), Paths.get(linkName))
                    symlinks++
                    skip(input, padded(size), buf)
                }
                '1' -> {
                    prepareParent(root, target, rel)
                    val linkRel = normalize(linkName) ?: throw IOException("Corrupt tar: empty hardlink target for $rel")
                    val src = safeResolve(root, linkRel)
                    if (!materializeHardlink(src, target, mode)) deferredHardlinks += Triple(target, linkRel, mode)
                    else if (isExec(mode)) execFiles += target
                    hardlinks++
                    skip(input, padded(size), buf) // hardlinks carry no data
                }
                '0', '\u0000', '7' -> {
                    prepareParent(root, target, rel)
                    deleteNoFollow(target)
                    target.outputStream().use { out ->
                        var left = size
                        while (left > 0) {
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n < 0) throw EOFException("Truncated tar entry: $rel")
                            out.write(buf, 0, n)
                            left -= n
                        }
                    }
                    skip(input, padded(size) - size, buf)
                    if (isExec(mode)) execFiles += target
                    files++
                }
                else -> { // '3','4','6' (char/block device, fifo) and unknown types: not needed, never fatal
                    skipped++
                    skip(input, padded(size), buf)
                }
            }
        }

        // Hardlinks whose target appeared later in the archive (rare; tar normally orders them).
        for ((target, linkRel, mode) in deferredHardlinks) {
            val src = safeResolve(root, linkRel)
            if (!materializeHardlink(src, target, mode)) {
                throw IOException("Corrupt tar: hardlink target $linkRel missing for ${target.relativeTo(root)}")
            }
            if (isExec(mode)) execFiles += target
        }
        for (f in execFiles) f.setExecutable(true, false)
        return Result(files, dirs, symlinks, hardlinks, skipped)
    }

    /**
     * Recursive delete that **never follows symlinks** (the rootfs has absolute symlinks such as
     * `/etc/...`; `File.deleteRecursively()` would descend into the host targets). Returns true
     * when [f] no longer exists.
     */
    fun deleteTree(f: File): Boolean {
        val p = f.toPath()
        if (Files.isSymbolicLink(p)) return runCatching { Files.delete(p) }.isSuccess
        if (!f.exists()) return true
        if (f.isDirectory) {
            f.listFiles()?.forEach { deleteTree(it) }
        }
        return f.delete() || !f.exists()
    }

    // ---------------------------------------------------------------------------------------------

    private const val BLOCK = 512

    private fun isExec(mode: Int) = (mode and 0b001_001_001) != 0

    /** Copies [src] into [dst] instead of linking. Returns false when [src] doesn't exist (yet). */
    private fun materializeHardlink(src: File, dst: File, mode: Int): Boolean {
        val srcPath = src.toPath()
        if (Files.isSymbolicLink(srcPath)) {
            deleteNoFollow(dst)
            Files.createSymbolicLink(dst.toPath(), Files.readSymbolicLink(srcPath))
            return true
        }
        if (!Files.exists(srcPath, LinkOption.NOFOLLOW_LINKS)) return false
        if (src.isDirectory) throw IOException("Corrupt tar: hardlink to directory ${src.name}")
        if (src.canonicalFile == dst.canonicalFile) return true
        deleteNoFollow(dst)
        src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
        if (isExec(mode) || src.canExecute()) dst.setExecutable(true, false)
        return true
    }

    private fun deleteNoFollow(f: File) {
        val p = f.toPath()
        if (Files.isSymbolicLink(p)) { Files.delete(p); return }
        if (f.exists() && !deleteTree(f)) throw IOException("Cannot replace ${f.absolutePath}")
    }

    private fun prepareParent(root: File, target: File, rel: String) {
        val parent = target.parentFile ?: return
        parent.mkdirs()
        if (!parent.isDirectory) throw IOException("Cannot create parent for $rel")
        // A parent reached through a symlink must still resolve inside the destination.
        val canon = parent.canonicalFile
        if (canon != root && !canon.path.startsWith(root.path + File.separator)) {
            throw IOException("Unsafe tar entry (escapes destination): $rel")
        }
    }

    /** Strips `./`, leading slashes and trailing slashes; rejects `..`. Null = archive root. */
    internal fun normalize(raw: String): String? {
        val parts = raw.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) throw IOException("Unsafe tar entry: $raw")
        return parts.joinToString("/").ifEmpty { null }
    }

    private fun safeResolve(root: File, rel: String): File = File(root, rel)

    private fun padded(size: Long): Long = (size + BLOCK - 1) / BLOCK * BLOCK

    private fun readFully(input: InputStream, b: ByteArray): Boolean {
        var off = 0
        while (off < b.size) {
            val n = input.read(b, off, b.size - off)
            if (n < 0) {
                if (off == 0) return false
                throw EOFException("Truncated tar header")
            }
            off += n
        }
        return true
    }

    private fun skip(input: InputStream, count: Long, buf: ByteArray) {
        var left = count
        while (left > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw EOFException("Truncated tar")
            left -= n
        }
    }

    private fun readString(input: InputStream, size: Long, buf: ByteArray): String {
        if (size > 1 shl 20) throw IOException("Corrupt tar: oversized metadata entry")
        val data = ByteArray(size.toInt())
        var off = 0
        while (off < data.size) {
            val n = input.read(data, off, data.size - off)
            if (n < 0) throw EOFException("Truncated tar metadata")
            off += n
        }
        skip(input, padded(size) - size, buf)
        val end = data.indexOf(0).let { if (it < 0) data.size else it }
        return String(data, 0, end, Charsets.UTF_8)
    }

    private fun parsePax(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        var i = 0
        val bytes = text.toByteArray(Charsets.UTF_8)
        while (i < bytes.size) {
            val sp = (i until bytes.size).firstOrNull { bytes[it] == ' '.code.toByte() } ?: break
            val len = String(bytes, i, sp - i, Charsets.US_ASCII).trim().toIntOrNull() ?: break
            if (len <= 0 || i + len > bytes.size) break
            val record = String(bytes, sp + 1, i + len - sp - 1, Charsets.UTF_8).trimEnd('\n')
            val eq = record.indexOf('=')
            if (eq > 0) out[record.substring(0, eq)] = record.substring(eq + 1)
            i += len
        }
        return out
    }

    private fun isUstar(h: ByteArray): Boolean =
        String(h, 257, 5, Charsets.US_ASCII) == "ustar" && h[262].toInt() == 0 // POSIX "ustar\0" (GNU uses "ustar  ")

    private fun cString(h: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && h[end].toInt() != 0) end++
        return String(h, off, end - off, Charsets.UTF_8)
    }

    /** Octal (space/NUL padded) or GNU base-256 (high bit set) numeric field. */
    internal fun parseNumeric(h: ByteArray, off: Int, len: Int): Long {
        if (h[off].toInt() and 0x80 != 0) {
            var v = (h[off].toLong() and 0x7F)
            for (i in off + 1 until off + len) v = (v shl 8) or (h[i].toLong() and 0xFF)
            return v
        }
        var v = 0L
        var i = off
        while (i < off + len && (h[i].toInt() == ' '.code || h[i].toInt() == 0)) i++
        while (i < off + len) {
            val c = h[i].toInt()
            if (c < '0'.code || c > '7'.code) break
            v = (v shl 3) + (c - '0'.code)
            i++
        }
        return v
    }

    private fun verifyChecksum(h: ByteArray) {
        val stored = parseNumeric(h, 148, 8)
        var unsigned = 0L
        var signed = 0L
        for (i in 0 until BLOCK) {
            val b = if (i in 148 until 156) ' '.code.toByte() else h[i]
            unsigned += b.toLong() and 0xFF
            signed += b.toLong()
        }
        if (stored != unsigned && stored != signed) throw IOException("Corrupt tar: header checksum mismatch")
    }
}
