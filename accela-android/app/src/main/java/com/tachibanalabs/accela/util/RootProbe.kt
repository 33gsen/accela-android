package com.tachibanalabs.accela.util

import android.util.Log
import com.tachibanalabs.accela.ui.i18n.tr
import java.io.File
import java.util.concurrent.TimeUnit

data class RootProbeResult(
    val available: Boolean,
    val exitCode: Int,
    val output: String,
    val command: String,
    val error: String? = null,
) {
    val summary: String
        get() = buildString {
            append("root=").append(if (available) tr("YES", "SIM") else tr("NO", "NÃO"))
            append(" · exit=").append(exitCode)
            if (output.isNotBlank()) append(" · ").append(output.replace("\n", " | "))
            error?.takeIf { it.isNotBlank() }?.let { append(tr(" · error: ", " · erro: ")).append(it.replace("\n", " | ")) }
            append(" · cmd: ").append(command)
        }
}

/**
 * Smoke test for the AYN Thor root path: the `/data/local/tmp/thor` wrapper (pservice
 * PServerBinder via app_process) runs commands as uid 0 in the `u:r:pservice:s0` context.
 *
 * Both the wrapper (a world-executable shell script) and the direct `app_process` fallback are
 * attempted from the app process itself. Results are logged under tag [TAG] so they can be read
 * with `adb logcat -s ACCELA_ROOT`; the skeleton also shows them in the "Root (pservice)" card.
 *
 * This is a diagnostic probe only — the app does not depend on root to run.
 */
object RootProbe {
    const val TAG = "ACCELA_ROOT"
    private const val WRAPPER = "/data/local/tmp/thor"
    private const val DEX = "/data/local/tmp/pserverexec.dex"
    private const val APP_PROCESS = "/system/bin/app_process"

    fun probe(): RootProbeResult {
        val wrapper = File(WRAPPER)
        val dex = File(DEX)
        Log.i(TAG, "probe start · wrapper=${wrapper.exists()} canExec=${wrapper.canExecute()} dex=${dex.exists()}")
        val attempts = buildList {
            if (wrapper.exists() && wrapper.canExecute()) add(listOf(WRAPPER, "id"))
            // Direct app_process fallback in case executing the script is blocked for the app domain.
            if (dex.exists()) add(listOf(APP_PROCESS, "/", "PServerExec", "id"))
        }
        if (attempts.isEmpty()) {
            return RootProbeResult(false, -1, "", "—", tr("wrapper/dex missing in /data/local/tmp", "wrapper/dex ausentes em /data/local/tmp"))
        }
        var lastError: String? = null
        for (command in attempts) {
            val (exit, out, err) = run(command)
            val line = "cmd='${command.joinToString(" ")}' exit=$exit out='${out.trim()}' err='${err.trim()}'"
            Log.i(TAG, line)
            if (exit == 0 && out.contains("uid=0")) {
                return RootProbeResult(true, exit, out.trim(), command.joinToString(" "), err.trim().ifBlank { null })
            }
            lastError = err.trim().ifBlank { "exit=$exit" }
        }
        return RootProbeResult(false, -1, "", attempts.first().joinToString(" "), lastError)
    }

    private fun run(command: List<String>): Triple<Int, String, String> {
        return try {
            val process = ProcessBuilder(command)
                .apply { environment()["CLASSPATH"] = DEX }
                .start()
            val out = process.inputStream.bufferedReader().use { it.readText() }
            val err = process.errorStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(8, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                Triple(-1, out, tr("timeout after 8s${if (err.isNotBlank()) " · $err" else ""}", "timeout após 8s${if (err.isNotBlank()) " · $err" else ""}"))
            } else {
                Triple(process.exitValue(), out, err)
            }
        } catch (t: Throwable) {
            Triple(-1, "", "${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
