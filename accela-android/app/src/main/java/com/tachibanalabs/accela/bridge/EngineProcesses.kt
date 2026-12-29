package com.tachibanalabs.accela.bridge

import android.os.Process as AndroidProcess
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.util.concurrent.TimeUnit

/** One line of the process table. */
internal data class ProcessRow(val pid: Int, val parent: Int, val command: String)

/**
 * Ends an engine run for real.
 *
 * `Process.destroy()` is not enough: on Android it only sends SIGTERM (`destroyForcibly()` too), and
 * proot ignores SIGTERM. The engine kept downloading after a cancel, and the next try on the same
 * game failed because its files were still in use. Killing proot alone can leave its children
 * running, so the whole tree goes.
 */
internal object EngineProcesses {
    private const val ROUNDS = 20
    private const val ROUND_MS = 50L
    private const val DOWNLOADER = "DepotDownloader.dll"
    private val PID = Regex("""pid=(\d+)""")

    /** Kills [process] and everything it started, and waits for it to be gone. */
    fun stop(process: Process) {
        pidOf(process)?.let { killTree(it) }
        // Also closes the streams, which releases whoever is still reading them.
        runCatching { process.destroy() }
        runCatching { process.waitFor(5, TimeUnit.SECONDS) }
    }

    /**
     * Only one download runs at a time, so a downloader that is alive before a new one starts was
     * left behind (e.g. the app was killed in the middle of a game).
     */
    fun stopLeftovers(self: Int = AndroidProcess.myPid()) {
        leftoverRoots(table(), self).forEach { killTree(it) }
    }

    /** Android has no public way to ask, but `toString()` has carried the pid since Android 8. */
    fun pidOf(process: Process): Int? = PID.find(process.toString())?.groupValues?.get(1)?.toIntOrNull()

    fun killTree(
        root: Int,
        rows: () -> List<ProcessRow> = ::table,
        kill: (Int) -> Unit = { pid -> runCatching { Os.kill(pid, OsConstants.SIGKILL) } },
    ) {
        // Children first and again until none is left: one may be starting another right now.
        repeat(ROUNDS) {
            val children = descendants(root, rows())
            if (children.isEmpty()) {
                kill(root)
                return
            }
            children.forEach(kill)
            Thread.sleep(ROUND_MS)
        }
        kill(root)
    }

    /** Everything started by [root], directly or not, without [root] itself. */
    fun descendants(root: Int, rows: List<ProcessRow>): List<Int> {
        val byParent = rows.groupBy { it.parent }
        val found = LinkedHashSet<Int>()
        val pending = ArrayDeque(listOf(root))
        while (pending.isNotEmpty()) {
            byParent[pending.removeFirst()].orEmpty().forEach { if (it.pid != root && found.add(it.pid)) pending.add(it.pid) }
        }
        return found.toList()
    }

    /** Topmost engine process of each running downloader; never the app ([self]) or above it. */
    fun leftoverRoots(rows: List<ProcessRow>, self: Int): List<Int> {
        val byPid = rows.associateBy { it.pid }
        return rows.filter { DOWNLOADER in it.command }.map { row ->
            var top = row
            while (true) {
                val parent = byPid[top.parent] ?: break
                if (parent.pid == self || parent.pid <= 1) break
                top = parent
            }
            top.pid
        }.distinct()
    }

    /** Android only shows an app its own processes here. Dead ones waiting to be collected are skipped. */
    fun table(proc: File = File("/proc")): List<ProcessRow> =
        proc.listFiles().orEmpty().mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            runCatching {
                val command = File(dir, "cmdline").readText().replace('\u0000', ' ').trim()
                parseStat(pid, File(dir, "stat").readText(), command)
            }.getOrNull()
        }

    /** `pid (name) state parent …`: the name may contain spaces and parentheses. */
    fun parseStat(pid: Int, stat: String, command: String): ProcessRow? {
        val fields = stat.substringAfterLast(')').trim().split(' ')
        if (fields.size < 2 || fields[0] == "Z" || fields[0] == "X") return null
        return ProcessRow(pid, fields[1].toIntOrNull() ?: return null, command)
    }
}
