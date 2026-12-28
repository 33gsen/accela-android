package com.tachibanalabs.accela.data.update

import com.tachibanalabs.accela.util.SemVer
import kotlinx.serialization.Serializable

/** The latest published release. */
@Serializable
data class UpdateInfo(
    val versionName: String,
    val tag: String,
    /** Null when it came from the GitHub API, which doesn't know it. */
    val versionCode: Int? = null,
    val apkUrl: String? = null,
    /** Lowercase hex. Without it the APK can't be checked, so it is never installed by ACCELA. */
    val sha256: String? = null,
    val size: Long? = null,
    /** ISO 8601, as published. */
    val publishedAt: String? = null,
    val notesEn: String = "",
    val notesPt: String = "",
) {
    /** False = the release exists, but only GitHub can deliver it. */
    val installable: Boolean get() = apkUrl != null && sha256 != null

    fun notes(portuguese: Boolean): String =
        (if (portuguese) notesPt.ifBlank { notesEn } else notesEn.ifBlank { notesPt }).trim()

    /** versionCode decides; the version name only when there is no code. */
    fun isNewerThan(installedCode: Int, installedName: String): Boolean {
        versionCode?.let { return it > installedCode }
        val latest = SemVer.parse(versionName) ?: return false
        val installed = SemVer.parse(installedName) ?: return false
        return latest > installed
    }
}

enum class AppUpdateFailure {
    OFFLINE,
    SERVER,
    SPACE,
    HASH,
    SIGNATURE,
    PERMISSION,
    INSTALL,
}

class AppUpdateException(val kind: AppUpdateFailure, message: String, cause: Throwable? = null) : Exception(message, cause)

/** What survives a restart. */
@Serializable
data class UpdateRecord(
    val checkedAtMs: Long = 0L,
    /** Null after a successful check = nothing published yet. */
    val latest: UpdateInfo? = null,
    val notifiedTag: String? = null,
)

/** When to look and when to tell, without Android. */
object AppUpdatePolicy {
    const val CHECK_TTL_MS = 24L * 60 * 60 * 1000

    /** A failed silent check is not repeated on every return to the app. */
    const val RETRY_MS = 60L * 60 * 1000

    fun shouldAutoCheck(enabled: Boolean, online: Boolean, checkedAtMs: Long, lastTryMs: Long?, now: Long): Boolean =
        enabled && online &&
            // A date in the future (clock moved back) counts as old.
            now - checkedAtMs !in 0 until CHECK_TTL_MS &&
            (lastTryMs == null || now - lastTryMs !in 0 until RETRY_MS)

    fun shouldNotify(enabled: Boolean, permitted: Boolean, latest: UpdateInfo?, notifiedTag: String?, newer: Boolean): Boolean =
        enabled && permitted && newer && latest != null && latest.tag != notifiedTag

    /** The APK is copied into the installer's session, so it takes its size twice. */
    fun requiredBytes(apkBytes: Long): Long = apkBytes * 2 + 64L * 1024 * 1024
}
