package com.tachibanalabs.accela.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import com.tachibanalabs.accela.data.update.ApkCheck
import com.tachibanalabs.accela.data.update.ApkIdentity
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.ui.state.InstallOutcome
import com.tachibanalabs.accela.util.startOnMainDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Reads APKs and hands them to Android's installer, which always asks the user. */
class ApkInstaller(private val context: Context) {

    private val packages: PackageManager get() = context.packageManager

    fun canInstall(): Boolean = runCatching { packages.canRequestPackageInstalls() }.getOrDefault(false)

    fun openPermission(): Boolean =
        context.startOnMainDisplay(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) ||
            context.startOnMainDisplay(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))

    /** Null when the app isn't installed. */
    fun installed(packageName: String): ApkIdentity? = identity { flags -> packages.getPackageInfo(packageName, flags) }

    /** Null when Android can't read the file. */
    fun read(apk: File): ApkIdentity? = identity { flags -> packages.getPackageArchiveInfo(apk.absolutePath, flags) }

    @Suppress("DEPRECATION")
    private fun identity(read: (flags: Int) -> PackageInfo?): ApkIdentity? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = read(PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info?.signingInfo?.apkContentsSigners.orEmpty()
            if (info != null && signers.isNotEmpty()) {
                return@runCatching ApkIdentity(info.packageName, PackageInfoCompat.getLongVersionCode(info), signers.map { ApkCheck.fingerprint(it.toByteArray()) }.toSet())
            }
            // Android 9 does not always fill signingInfo for an APK file.
        }
        val info = read(PackageManager.GET_SIGNATURES) ?: return@runCatching null
        val signers = info.signatures.orEmpty().filterNotNull().map { ApkCheck.fingerprint(it.toByteArray()) }.toSet()
        ApkIdentity(info.packageName, PackageInfoCompat.getLongVersionCode(info), signers)
    }.getOrNull()

    /** Waits for the user's answer to Android's own question. */
    suspend fun install(apk: File, packageName: String): InstallOutcome {
        val answer = CompletableDeferred<InstallOutcome>()
        try {
            withContext(Dispatchers.IO) { commit(apk, packageName, answer) }
        } catch (c: CancellationException) {
            throw c
        } catch (_: IOException) {
            return InstallOutcome.Failed(AppUpdateFailure.SPACE)
        } catch (_: Exception) {
            return InstallOutcome.Failed(AppUpdateFailure.INSTALL)
        }
        return answer.await()
    }

    private fun commit(apk: File, packageName: String, answer: CompletableDeferred<InstallOutcome>) {
        val installer = packages.packageInstaller
        // Sessions the user never answered would keep a copy of the APK each, and whoever still waits
        // for one of them would wait forever.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        ApkInstallReceiver.waiting?.second?.complete(InstallOutcome.Dismissed)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output, 256 * 1024) }
                    session.fsync(output)
                }
                ApkInstallReceiver.waiting = id to answer
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val status = PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, ApkInstallReceiver::class.java),
                    // Mutable: the installer adds its answer to this explicit intent.
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                )
                session.commit(status.intentSender)
            }
        } catch (t: Throwable) {
            runCatching { installer.abandonSession(id) }
            throw t
        }
    }
}

/** Answers of Android's installer. Not exported: only our PendingIntent reaches it. */
class ApkInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val (session, answer) = waiting ?: return
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != session) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm == null || !context.applicationContext.startOnMainDisplay(confirm)) {
                    answer.complete(InstallOutcome.Failed(AppUpdateFailure.INSTALL))
                }
            }
            else -> answer.complete(installOutcome(status))
        }
    }

    companion object {
        /** Session being installed and who waits for its answer. */
        @Volatile
        internal var waiting: Pair<Int, CompletableDeferred<InstallOutcome>>? = null
    }
}

internal fun installOutcome(status: Int): InstallOutcome = when (status) {
    PackageInstaller.STATUS_SUCCESS -> InstallOutcome.Success
    PackageInstaller.STATUS_FAILURE_ABORTED -> InstallOutcome.Dismissed
    PackageInstaller.STATUS_FAILURE_STORAGE -> InstallOutcome.Failed(AppUpdateFailure.SPACE)
    PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallOutcome.Failed(AppUpdateFailure.SIGNATURE)
    else -> InstallOutcome.Failed(AppUpdateFailure.INSTALL)
}
