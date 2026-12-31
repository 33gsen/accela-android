package com.tachibanalabs.accela.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.tachibanalabs.accela.data.update.ApkIdentity
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.state.InstallOutcome
import com.tachibanalabs.accela.ui.state.PortPlatform
import com.tachibanalabs.accela.util.startOnMainDisplay
import java.io.File

class AndroidPortPlatform(private val context: Context) : PortPlatform {
    private val installer = ApkInstaller(context)
    private val packages get() = context.packageManager

    override fun installed(packageName: String): ApkIdentity? = installer.installed(packageName)

    override fun installedSize(packageName: String): Long? =
        runCatching { File(packages.getApplicationInfo(packageName, 0).sourceDir).length() }.getOrNull()?.takeIf { it > 0L }

    override fun read(apk: File): ApkIdentity? = installer.read(apk)

    override fun canInstall(): Boolean = installer.canInstall()

    override fun openInstallPermission(): Boolean = installer.openPermission()

    override suspend fun install(apk: File, packageName: String): InstallOutcome = installer.install(apk, packageName)

    override fun remove(packageName: String): Boolean = context.startOnMainDisplay(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))

    override fun open(packageName: String): Boolean = packages.getLaunchIntentForPackage(packageName)?.let(context::startOnMainDisplay) == true

    override fun openPage(url: String): Boolean = context.openLink(url)

    override fun filesChanged() {
        runCatching { context.contentResolver.notifyChange(PortFilesProvider.rootsUri(context.packageName), null) }
    }
}
