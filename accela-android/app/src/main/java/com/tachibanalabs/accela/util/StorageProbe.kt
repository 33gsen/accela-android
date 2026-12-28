package com.tachibanalabs.accela.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import com.tachibanalabs.accela.ui.i18n.tr
import java.io.File

data class StorageProbeResult(val ok: Boolean, val lines: List<String>) {
    val summary: String get() = lines.joinToString("\n")
}

/**
 * Storage diagnostics used by the skeleton and by the "Status/Diagnóstico" screen later.
 *
 * The target directory is the configured destination (default: <primary>/Games/ACCELA), where the app (and the embedded proot engine, same
 * UID) writes downloaded games and `.accela/meta.json`. With targetSdk 28 the legacy permission
 * model applies: READ/WRITE_EXTERNAL_STORAGE + requestLegacyExternalStorage allow direct writes.
 * [probe] only creates a transient `.accela_probe_*.tmp` file and removes it again; it never
 * touches existing games.
 */
object StorageProbe {
    val TARGET_DIR: String get() = StoragePaths.defaultDestination()

    val LEGACY_PERMISSIONS: Array<String> =
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    fun hasLegacyStoragePermission(context: Context): Boolean =
        LEGACY_PERMISSIONS.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    fun hasAllFilesAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            hasLegacyStoragePermission(context)
        }

    fun hasStorageAccess(context: Context): Boolean =
        hasLegacyStoragePermission(context) || hasAllFilesAccess(context)

    fun probe(): StorageProbeResult {
        val lines = mutableListOf<String>()
        lines += tr("storage state: ${Environment.getExternalStorageState()}", "estado do armazenamento: ${Environment.getExternalStorageState()}")
        val dir = File(TARGET_DIR)
        return try {
            val existed = dir.exists()
            lines += tr("$TARGET_DIR: ${if (existed) "exists" else "does not exist, creating…"}", "$TARGET_DIR: ${if (existed) "existe" else "não existe, criando…"}")
            if (!existed && !dir.mkdirs() && !dir.exists()) {
                return StorageProbeResult(false, lines + tr("mkdirs() failed", "mkdirs() falhou"))
            }
            val probe = File(dir, ".accela_probe_${System.currentTimeMillis()}.tmp")
            val payload = "accela-probe ${System.currentTimeMillis()}"
            probe.writeText(payload)
            val readBack = probe.readText()
            val deleted = probe.delete()
            lines += tr("write: ${probe.name} (${probe.length()} bytes) · read: ${if (readBack == payload) "OK" else "MISMATCH"}", "escrita: ${probe.name} (${probe.length()} bytes) · leitura: ${if (readBack == payload) "OK" else "DIVERGIU"}")
            lines += tr("cleanup: ${if (deleted) "OK" else "FAILED"} · items in Games/Pc: ${dir.list()?.size ?: -1}", "limpeza: ${if (deleted) "OK" else "FALHOU"} · itens em Games/Pc: ${dir.list()?.size ?: -1}")
            StorageProbeResult(ok = readBack == payload, lines = lines)
        } catch (t: Throwable) {
            StorageProbeResult(false, lines + "${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
