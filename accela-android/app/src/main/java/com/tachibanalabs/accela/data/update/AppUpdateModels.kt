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

    fun notes(portuguese: Boolean): String = pickNotes(notesEn, notesPt, portuguese)

    /** versionCode decides; the version name only when there is no code. */
    fun isNewerThan(installedCode: Int, installedName: String): Boolean = compareTo(installedCode, installedName) > 0

    fun isOlderThan(installedCode: Int, installedName: String): Boolean = compareTo(installedCode, installedName) < 0

    /** 0 also when the versions can't be compared. */
    private fun compareTo(installedCode: Int, installedName: String): Int {
        versionCode?.let { return it.compareTo(installedCode) }
        val latest = SemVer.parse(versionName) ?: return 0
        val installed = SemVer.parse(installedName) ?: return 0
        return latest.compareTo(installed)
    }
}

private fun pickNotes(en: String, pt: String, portuguese: Boolean): String =
    (if (portuguese) pt.ifBlank { en } else en.ifBlank { pt }).trim()

/**
 * The notes of the version that is running. The build puts them in the APK (BundleReleaseNotes), so
 * "What's new" never needs the network, wherever the update came from.
 */
data class BundledNotes(val en: String, val pt: String) {
    fun text(portuguese: Boolean): String = pickNotes(en, pt, portuguese)

    companion object {
        const val EN_ASSET = "release-notes/en.md"
        const val PT_ASSET = "release-notes/pt-BR.md"

        /** [open] returns null for an asset that can't be read. Null = nothing to show. */
        fun read(open: (asset: String) -> String?): BundledNotes? =
            BundledNotes(open(EN_ASSET).orEmpty(), open(PT_ASSET).orEmpty()).takeIf { it.text(portuguese = false).isNotEmpty() }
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
    /** Release the user closed on screen. One that has to come from GitHub doesn't open by itself again. */
    val dismissedTag: String? = null,
    /** Newest version whose "What's new" was already shown here (or that was installed fresh). */
    val seenVersionCode: Int? = null,
)

/** When to look and when to tell, without Android. */
object AppUpdatePolicy {
    const val CHECK_TTL_MS = 4L * 60 * 60 * 1000

    /** A failed silent check is not repeated on every return to the app. */
    const val RETRY_MS = 60L * 60 * 1000

    fun shouldAutoCheck(online: Boolean, checkedAtMs: Long, lastTryMs: Long?, now: Long): Boolean =
        online &&
            // A date in the future (clock moved back) counts as old.
            now - checkedAtMs !in 0 until CHECK_TTL_MS &&
            (lastTryMs == null || now - lastTryMs !in 0 until RETRY_MS)

    fun shouldNotify(enabled: Boolean, permitted: Boolean, latest: UpdateInfo?, notifiedTag: String?, newer: Boolean): Boolean =
        enabled && permitted && newer && latest != null && latest.tag != notifiedTag

    /**
     * Whether an update opens on screen. One that ACCELA can install always does; one that only GitHub can
     * deliver does once, and again when the user [asked] (a manual check, the notification).
     */
    fun shouldOffer(asked: Boolean, latest: UpdateInfo?, dismissedTag: String?, newer: Boolean): Boolean =
        newer && latest != null && (asked || latest.installable || latest.tag != dismissedTag)

    /** The APK is copied into the installer's session, so it takes its size twice. */
    fun requiredBytes(apkBytes: Long): Long = apkBytes * 2 + 64L * 1024 * 1024
}

/** "What's new" opens once per version, and never on a fresh install. */
object WhatsNewPolicy {
    enum class Launch {
        SHOW,

        /** Nothing to tell, but from now on this version counts as seen. */
        REMEMBER,
        NOTHING,
    }

    /**
     * [seenCode] is null on installs older than this record and on fresh ones; [updatedBefore]
     * (Android's install and update dates differ) tells them apart.
     */
    fun onLaunch(seenCode: Int?, currentCode: Int, updatedBefore: Boolean): Launch = when {
        seenCode == null -> if (updatedBefore) Launch.SHOW else Launch.REMEMBER
        currentCode > seenCode -> Launch.SHOW
        // The same version again, or an older one put back: already read.
        else -> Launch.NOTHING
    }
}
