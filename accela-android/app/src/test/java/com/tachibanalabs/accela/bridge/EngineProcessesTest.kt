package com.tachibanalabs.accela.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** Cancelling a download has to end the engine, or the next try finds its files in use. */
class EngineProcessesTest {
    private val app = 100
    private val rows = listOf(
        ProcessRow(app, 50, "com.tachibanalabs.accela"),
        ProcessRow(200, app, "proot -r rootfs /opt/accela/bin/accela-engine"),
        ProcessRow(201, 200, "python3 run.py --args-file /tmp/args.1.txt"),
        ProcessRow(202, 201, "dotnet /opt/accela/deps/DepotDownloader/DepotDownloader.dll -app 1"),
        // Reading game versions at the same time.
        ProcessRow(300, app, "proot -r rootfs /opt/accela/bin/accela-engine"),
        ProcessRow(301, 300, "dotnet /opt/accela/deps/DepotDownloader/AccelaPics.dll 1"),
    )

    private val kill9 = { pid: Int -> ProcessBuilder("kill", "-9", "$pid").start().waitFor(); Unit }

    @Test
    fun `the whole tree is found and nothing else`() {
        assertEquals(listOf(201, 202), EngineProcesses.descendants(200, rows))
        assertEquals(emptyList<Int>(), EngineProcesses.descendants(999, rows))
    }

    @Test
    fun `only a downloader counts as left behind`() {
        assertEquals("up to its proot, never the app", listOf(200), EngineProcesses.leftoverRoots(rows, app))
        assertEquals(emptyList<Int>(), EngineProcesses.leftoverRoots(rows.filter { it.pid >= 300 || it.pid == app }, app))
    }

    @Test
    fun `a downloader whose app was killed is found from init`() {
        val orphan = listOf(ProcessRow(app, 50, "com.tachibanalabs.accela"), ProcessRow(201, 1, "python3 run.py"), ProcessRow(202, 201, "dotnet DepotDownloader.dll"))
        assertEquals(listOf(201), EngineProcesses.leftoverRoots(orphan, app))
    }

    @Test
    fun `stat lines with odd names and dead processes`() {
        assertEquals(ProcessRow(7, 42, "x"), EngineProcesses.parseStat(7, "7 (a) b (c) S 42 7 7 0", "x"))
        assertNull(EngineProcesses.parseStat(7, "7 (dotnet) Z 42 7 7 0", ""))
        assertNull(EngineProcesses.parseStat(7, "", ""))
    }

    @Test
    fun `stops an engine that ignores SIGTERM and has children of its own`() {
        assumeTrue(File("/proc/self/stat").canRead())
        // Like proot: SIGTERM is ignored, and the work happens two processes further down.
        val engine = ProcessBuilder("sh", "-c", "trap '' TERM; sh -c 'trap \"\" TERM; sleep 60 & wait' & wait; sleep 60").start()
        val pid = requireNotNull(EngineProcesses.pidOf(engine))
        fun children() = EngineProcesses.descendants(pid, EngineProcesses.table())
        val limit = System.currentTimeMillis() + 5_000
        while (children().size < 2 && System.currentTimeMillis() < limit) Thread.sleep(20)
        val before = children()
        assertEquals(2, before.size)

        engine.destroy()
        assertFalse("destroy() alone doesn't stop it", engine.waitFor(500, TimeUnit.MILLISECONDS))

        EngineProcesses.killTree(pid, kill = kill9)
        assertTrue(engine.waitFor(5, TimeUnit.SECONDS))
        Thread.sleep(100)
        assertEquals(emptyList<Int>(), EngineProcesses.table().map { it.pid }.filter { it in before })
    }
}
