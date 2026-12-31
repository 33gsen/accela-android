package com.tachibanalabs.accela.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tachibanalabs.accela.BuildConfig
import com.tachibanalabs.accela.MainActivity
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.bridge.EngineAssets
import com.tachibanalabs.accela.data.update.ApkCheck
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.BundledNotes
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppUpdatePlatform
import com.tachibanalabs.accela.ui.state.InstallOutcome
import java.io.File

/** Route of the notification tap: the update on screen, with Settings → Updates behind it. */
const val UPDATES_ROUTE = "updates"

internal const val CHANNEL_APP_UPDATES = "accela_app_updates"
private const val APP_UPDATE_ID = 4103

/** Android side of ACCELA's own updates: signatures, installer, permission and notification. */
class AndroidAppUpdatePlatform(private val context: Context) : AppUpdatePlatform {

    private val packages: PackageManager get() = context.packageManager
    private val installer = ApkInstaller(context)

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
            installed = installer.installed(context.packageName),
            candidate = installer.read(apk),
        )
    }.getOrDefault(AppUpdateFailure.SIGNATURE)

    // ---- permission and installer ---------------------------------------------------------------

    override fun canInstall(): Boolean = installer.canInstall()

    override fun openInstallPermission(): Boolean = installer.openPermission()

    override suspend fun install(apk: File): InstallOutcome = installer.install(apk, context.packageName)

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
