package com.tachibanalabs.accela.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Storage permissions. With targetSdk 28 the legacy model applies: READ/WRITE_EXTERNAL_STORAGE +
 * requestLegacyExternalStorage allow direct writes for the app and for the embedded engine (same
 * UID). "All files" access is only offered on Android 11+ when a real write failed
 * ([DestinationAccess]); it is never asked for up front.
 */
object StorageProbe {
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

    /** Android 11+: the screen with the "all files" switch. False when the device has none. */
    fun openAllFilesAccess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val screens = listOf(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null)),
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        )
        return screens.any { intent ->
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
    }

    /** ACCELA's page in Android's settings, where a permission denied for good can still be given. */
    fun openAppSettings(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}
