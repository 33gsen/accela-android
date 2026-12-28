package com.tachibanalabs.accela.bridge

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

/**
 * Hardlink-safe engine extraction (Issue: "tar: can't link './rootfs/usr/bin/uncompress' ->
 * './rootfs/usr/bin/gunzip': Permission denied" on phones). Builds GNU-format tar.gz archives
 * byte-by-byte, like the real engine payload (`ustar  ` magic, `L` long names, symlinks, 1 hardlink).
 */
class TarGzExtractorTest {

    @get:Rule val tmp = TemporaryFolder()

    // --- tiny GNU tar writer -------------------------------------------------------------------

    private class TarBuilder {
        private val out = ByteArrayOutputStream()

        fun dir(name: String) = entry(name, '5', ByteArray(0), mode = "755")
        fun file(name: String, data: String, mode: String = "644") = entry(name, '0', data.toByteArray(), mode)
        fun symlink(name: String, target: String) = entry(name, '2', ByteArray(0), mode = "777", link = target)
        fun hardlink(name: String, target: String, mode: String = "755") = entry(name, '1', ByteArray(0), mode, link = target)

        fun entry(name: String, type: Char, data: ByteArray, mode: String, link: String = ""): TarBuilder {
            if (name.length > 100) { // GNU long name, exactly like GNU tar emits it
                val ln = (name + "\u0000").toByteArray()
                writeHeader("././@LongLink", 'L', ln.size.toLong(), "644", "")
                writeData(ln)
            }
            writeHeader(name.take(100), type, data.size.toLong(), mode, link)
            writeData(data)
            return this
        }

        private fun writeHeader(name: String, type: Char, size: Long, mode: String, link: String) {
            val h = ByteArray(512)
            fun put(off: Int, s: String) { s.toByteArray().copyInto(h, off) }
            put(0, name)
            put(100, mode.padStart(7, '0'))
            put(108, "0000000"); put(116, "0000000")
            put(124, java.lang.Long.toOctalString(size).padStart(11, '0'))
            put(136, "00000000000")
            for (i in 148 until 156) h[i] = ' '.code.toByte()
            h[156] = type.code.toByte()
            put(157, link)
            put(257, "ustar  ") // GNU magic + version (same as engine-payload.tgz)
            val sum = h.sumOf { it.toInt() and 0xFF }
            put(148, java.lang.Integer.toOctalString(sum).padStart(6, '0'))
            h[154] = 0; h[155] = ' '.code.toByte()
            out.write(h)
        }

        private fun writeData(d: ByteArray) {
            out.write(d)
            val pad = (512 - d.size % 512) % 512
            out.write(ByteArray(pad))
        }

        fun tarBytes(): ByteArray = out.toByteArray() + ByteArray(1024)

        fun tgz(): ByteArray = ByteArrayOutputStream().also { bo ->
            GZIPOutputStream(bo).use { it.write(tarBytes()) }
        }.toByteArray()
    }

    private fun engineLike(): TarBuilder = TarBuilder()
        .dir("./")
        .file("./ENGINE.json", "{\"version\":\"1\"}")
        .file("./accela", "#!/system/bin/sh\necho accela\n", mode = "755")
        .dir("./proot/")
        .file("./proot/libproot.so", "ELF-proot", mode = "755")
        .dir("./rootfs/")
        .dir("./rootfs/usr/")
        .dir("./rootfs/usr/bin/")
        .symlink("./rootfs/bin", "usr/bin")
        .file("./rootfs/usr/bin/gunzip", "#!/bin/sh\nexec gzip -d \"$@\"\n", mode = "755")
        .hardlink("./rootfs/usr/bin/uncompress", "./rootfs/usr/bin/gunzip")
        .symlink("./rootfs/etc-awk", "/usr/bin/mawk")
        .dir("./rootfs/opt/")
        .dir("./rootfs/opt/accela/")
        .dir("./rootfs/opt/accela/bin/")
        .file("./rootfs/opt/accela/bin/accela-engine", "ELF-engine", mode = "755")

    // --- tests ---------------------------------------------------------------------------------

    @Test
    fun hardlinkEntryBecomesIndependentCopyWithSameContentAndExecBit() {
        val dest = tmp.newFolder("engine")
        val res = TarGzExtractor.extractTarGz(ByteArrayInputStream(engineLike().tgz()), dest)

        val gunzip = File(dest, "rootfs/usr/bin/gunzip")
        val uncompress = File(dest, "rootfs/usr/bin/uncompress")
        assertTrue(uncompress.isFile)
        assertFalse(Files.isSymbolicLink(uncompress.toPath()))
        assertArrayEquals(gunzip.readBytes(), uncompress.readBytes())
        assertTrue(uncompress.canExecute())
        assertEquals(1, res.hardlinks)
        // Independent copy, not a link: editing one must not change the other.
        uncompress.writeText("changed")
        assertTrue(gunzip.readText().contains("gzip -d"))
    }

    @Test
    fun symlinksAreRecreatedVerbatimIncludingAbsoluteGuestTargets() {
        val dest = tmp.newFolder("engine")
        val res = TarGzExtractor.extractTarGz(ByteArrayInputStream(engineLike().tgz()), dest)
        assertEquals(2, res.symlinks)
        assertEquals("usr/bin", Files.readSymbolicLink(File(dest, "rootfs/bin").toPath()).toString())
        assertEquals("/usr/bin/mawk", Files.readSymbolicLink(File(dest, "rootfs/etc-awk").toPath()).toString())
        // Relative symlink resolves inside the rootfs.
        assertTrue(File(dest, "rootfs/bin/gunzip").isFile)
    }

    @Test
    fun executeBitsFollowHeaderMode() {
        val dest = tmp.newFolder("engine")
        TarGzExtractor.extractTarGz(ByteArrayInputStream(engineLike().tgz()), dest)
        assertTrue(File(dest, "accela").canExecute())
        assertTrue(File(dest, "rootfs/opt/accela/bin/accela-engine").canExecute())
        assertFalse(File(dest, "ENGINE.json").canExecute())
    }

    @Test
    fun gnuLongNamesAreHonoured() {
        val longDir = "./rootfs/usr/share/" + "x".repeat(60) + "/" + "y".repeat(40)
        val tar = TarBuilder().dir("./").file("$longDir/data.txt", "long!")
        val dest = tmp.newFolder("long")
        TarGzExtractor.extractTarGz(ByteArrayInputStream(tar.tgz()), dest)
        assertEquals("long!", File(dest, longDir.removePrefix("./") + "/data.txt").readText())
    }

    @Test
    fun hardlinkBeforeItsTargetIsResolvedAtTheEnd() {
        val tar = TarBuilder()
            .hardlink("./b", "./a", mode = "644")
            .file("./a", "AAA")
        val dest = tmp.newFolder("order")
        TarGzExtractor.extractTarGz(ByteArrayInputStream(tar.tgz()), dest)
        assertEquals("AAA", File(dest, "b").readText())
    }

    @Test
    fun hardlinkToSymlinkClonesTheSymlink() {
        val tar = TarBuilder().symlink("./s", "target-file").hardlink("./h", "./s")
        val dest = tmp.newFolder("hs")
        TarGzExtractor.extractTarGz(ByteArrayInputStream(tar.tgz()), dest)
        assertEquals("target-file", Files.readSymbolicLink(File(dest, "h").toPath()).toString())
    }

    @Test
    fun pathTraversalIsRejected() {
        val dest = tmp.newFolder("evil")
        for (tar in listOf(
            TarBuilder().file("../escape.txt", "x"),
            TarBuilder().symlink("./out", "/tmp").file("./out/pwned.txt", "x"),
        )) {
            try {
                TarGzExtractor.extractTarGz(ByteArrayInputStream(tar.tgz()), dest)
                fail("expected IOException")
            } catch (_: IOException) {
            }
        }
        assertFalse(File(dest.parentFile, "escape.txt").exists())
    }

    @Test
    fun corruptHeaderFails() {
        val bytes = engineLike().tarBytes()
        bytes[10] = (bytes[10] + 1).toByte() // breaks checksum of the first header
        try {
            TarGzExtractor.extractTar(ByteArrayInputStream(bytes), tmp.newFolder("c"))
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test
    fun deleteTreeDoesNotFollowSymlinks() {
        val outside = tmp.newFolder("outside")
        val keep = File(outside, "keep.txt").apply { writeText("keep") }
        val tree = tmp.newFolder("tree")
        Files.createSymbolicLink(File(tree, "link").toPath(), outside.toPath())
        File(tree, "f").writeText("x")
        assertTrue(TarGzExtractor.deleteTree(tree))
        assertFalse(tree.exists())
        assertTrue(keep.isFile)
    }

    // --- EngineAssets.installPayload (atomic staging + retry) ----------------------------------

    @Test
    fun installPayloadProducesValidLayoutAndCleansStaging() {
        val engineDir = File(tmp.root, "files/engine")
        EngineAssets.installPayload({ ByteArrayInputStream(engineLike().tgz()) }, engineDir)
        assertTrue(EngineAssets.isEngineLayout(engineDir))
        assertTrue(File(engineDir, "rootfs/usr/bin/uncompress").isFile)
        assertFalse(File(engineDir.parentFile, "engine.staging").exists())
        assertFalse(File(engineDir.parentFile, "engine.old").exists())
    }

    @Test
    fun failedInstallLeavesNoHalfEngineAndRetrySucceeds() {
        val engineDir = File(tmp.root, "files/engine")
        // Truncated gzip/tar → failure in the middle of the stream.
        val good = engineLike().tgz()
        val truncated = good.copyOf(good.size / 2)
        try {
            EngineAssets.installPayload({ ByteArrayInputStream(truncated) }, engineDir)
            fail("expected failure")
        } catch (_: Exception) {
        }
        assertFalse(engineDir.exists())
        assertFalse(File(engineDir.parentFile, "engine.staging").exists())

        // Payload without the required layout must be rejected too.
        try {
            EngineAssets.installPayload({ ByteArrayInputStream(TarBuilder().file("./x", "y").tgz()) }, engineDir)
            fail("expected failure")
        } catch (_: IOException) {
        }
        assertFalse(engineDir.exists())

        // "Try again" works.
        EngineAssets.installPayload({ ByteArrayInputStream(good) }, engineDir)
        assertTrue(EngineAssets.isEngineLayout(engineDir))
    }

    @Test
    fun staleHalfExtractedEngineIsReplaced() {
        val engineDir = File(tmp.root, "files/engine").apply { mkdirs() }
        File(engineDir, "accela").writeText("stale") // half state from an older failed tar run
        File(engineDir.parentFile, "engine.staging/junk").apply { parentFile.mkdirs(); writeText("j") }
        EngineAssets.installPayload({ ByteArrayInputStream(engineLike().tgz()) }, engineDir)
        assertTrue(EngineAssets.isEngineLayout(engineDir))
        assertTrue(File(engineDir, "accela").readText().contains("echo accela"))
        assertFalse(File(engineDir.parentFile, "engine.staging").exists())
    }

    /** Real payload (GNU tar, 2.7k entries, 1 hardlink) when present in the workspace. */
    @Test
    fun realEnginePayloadExtractsWhenAvailable() {
        val payload = listOf(
            File("src/main/assets/engine/engine-payload.tgz"),
            File("app/src/main/assets/engine/engine-payload.tgz"),
        ).firstOrNull { it.isFile } ?: return
        val engineDir = File(tmp.root, "files/engine")
        val res = EngineAssets.installPayload({ payload.inputStream() }, engineDir)
        assertTrue(EngineAssets.isEngineLayout(engineDir))
        assertEquals(1, res.hardlinks)
        assertTrue("files=${res.files}", res.files >= 2000)
        assertTrue("symlinks=${res.symlinks}", res.symlinks >= 300)
        val dotnet = File(engineDir, "rootfs/opt/accela/dotnet/dotnet")
        assertTrue(dotnet.isFile && dotnet.length() > 0)
        val gunzip = File(engineDir, "rootfs/usr/bin/gunzip")
        val uncompress = File(engineDir, "rootfs/usr/bin/uncompress")
        assertArrayEquals(gunzip.readBytes(), uncompress.readBytes())
        EngineAssets.EXECUTABLES.forEach { rel ->
            val f = File(engineDir, rel)
            if (f.isFile) assertTrue("$rel must be executable", f.canExecute())
        }
    }
}
