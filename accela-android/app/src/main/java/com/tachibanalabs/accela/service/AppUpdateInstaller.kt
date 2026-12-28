package com.tachibanalabs.accela.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import com.tachibanalabs.accela.BuildConfig
import com.tachibanalabs.accela.MainActivity
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.bridge.EngineAssets
import com.tachibanalabs.accela.data.update.ApkCheck
import com.tachibanalabs.accela.data.update.ApkIdentity
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.BundledNotes
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppUpdatePlatform
import com.tachibanalabs.accela.ui.state.InstallOutcome
import com.tachibanalabs.accela.util.startOnMainDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Route of the notification tap: the update on screen, with Settings → Updates behind it. */
const val UPDATES_ROUTE = "updates"

internal const val CHANNEL_APP_UPDATES = "accela_app_updates"
private const val APP_UPDATE_ID = 4103

/** Android side of ACCELA's own updates: signatures, installer, permission and notification. */
class AndroidAppUpdatePlatform(private val context: Context) : AppUpdatePlatform {

    private val packages: PackageManager get() = context.packageManager

    override val versionCode: Int = BuildConfig.VERSION_CODE
    override val versionName: String = BuildConfig.VERSION_NAME

    override fun online(): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    // ---- verification ---------------------------------------------------------------------------

    override fun verify(apk: File, info: UpdateInfo): AppUpdateFailure? = runCatching {
        ApkCheck.problem(
            expectedSha256 = info.sha256,
            actualSha256 = ApkCheck.sha256(apk),
            installed = identity { flags -> packages.getPackageInfo(context.packageName, flags) },
            candidate = identity { flags -> packages.getPackageArchiveInfo(apk.absolutePath, flags) },
        )
    }.getOrDefault(AppUpdateFailure.SIGNATURE)

    @Suppress("DEPRECATION")
    private fun identity(read: (flags: Int) -> PackageInfo?): ApkIdentity? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = read(PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info?.signingInfo?.apkContentsSigners.orEmpty()
            if (info != null && signers.isNotEmpty()) {
                return ApkIdentity(info.packageName, PackageInfoCompat.getLongVersionCode(info), signers.map { ApkCheck.fingerprint(it.toByteArray()) }.toSet())
            }
            // Android 9 does not always fill signingInfo for an APK file.
        }
        val info = read(PackageManager.GET_SIGNATURES) ?: return null
        val signers = info.signatures.orEmpty().filterNotNull().map { ApkCheck.fingerprint(it.toByteArray()) }.toSet()
        return ApkIdentity(info.packageName, PackageInfoCompat.getLongVersionCode(info), signers)
    }

    // ---- permission and installer ---------------------------------------------------------------

    override fun canInstall(): Boolean = runCatching { packages.canRequestPackageInstalls() }.getOrDefault(false)

    override fun openInstallPermission(): Boolean =
        context.startOnMainDisplay(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) ||
            context.startOnMainDisplay(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))

    override suspend fun install(apk: File): InstallOutcome {
        val answer = CompletableDeferred<InstallOutcome>()
        try {
            withContext(Dispatchers.IO) { commit(apk, answer) }
        } catch (c: CancellationException) {
            throw c
        } catch (_: IOException) {
            return InstallOutcome.Failed(AppUpdateFailure.SPACE)
        } catch (_: Exception) {
            return InstallOutcome.Failed(AppUpdateFailure.INSTALL)
        }
        return answer.await()
    }

    private fun commit(apk: File, answer: CompletableDeferred<InstallOutcome>) {
        val installer = packages.packageInstaller
        // Sessions the user never answered would keep a copy of the APK each.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("accela.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output, 256 * 1024) }
                    session.fsync(output)
                }
                AppUpdateInstallReceiver.waiting = id to answer
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val status = PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, AppUpdateInstallReceiver::class.java),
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

    // ---- notification ---------------------------------------------------------------------------

    override fun canNotify(): Boolean = runCatching {
        ensureAccelaNotificationChannels(context)
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(CHANNEL_APP_UPDATES)?.importance != NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(false)

    override fun notify(info: UpdateInfo) {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_ROUTE, UPDATES_ROUTE)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_accela)
            .setContentTitle(tr("ACCELA ${info.versionName} is available", "ACCELA ${info.versionName} disponível"))
            .setContentText(tr("Tap to see what's new and update.", "Toque para ver as novidades e atualizar."))
            .setAutoCancel(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    UPDATES_ROUTE.hashCode(),
                    open,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(APP_UPDATE_ID, notification) }
    }

    override fun cancelNotification() {
        runCatching { context.getSystemService(NotificationManager::class.java).cancel(APP_UPDATE_ID) }
    }

    override fun engineVersion(): String? = runCatching { EngineAssets(context).version() }.getOrNull()

    // ---- this version ---------------------------------------------------------------------------

    override fun updatedBefore(): Boolean = runCatching {
        val info = packages.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)

    override fun bundledNotes(): BundledNotes? = BundledNotes.read { asset ->
        runCatching { context.assets.open(asset).bufferedReader().use { it.readText() } }.getOrNull()
    }
}

/** Answers of Android's installer for ACCELA's own update. Not exported: only our PendingIntent reaches it. */
class AppUpdateInstallReceiver : BroadcastReceiver() {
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
