package com.tachibanalabs.accela.data.update

/** Where ACCELA releases live. The only place that knows the repository and its asset names. */
object AppUpdateConfig {
    const val REPO_URL = "https://github.com/33gsen/accela-android"
    const val RELEASES_URL = "$REPO_URL/releases"
    const val APK_NAME = "Accela.apk"
    const val SUMS_NAME = "SHA256SUMS"

    /** Release contract, written by the release workflow. `latest` never points to a pre-release. */
    const val LATEST_JSON_URL = "$RELEASES_URL/latest/download/latest.json"

    /** Fallback when `latest.json` is missing or unreadable. */
    const val API_LATEST_URL = "https://api.github.com/repos/33gsen/accela-android/releases/latest"

    const val OBTAINIUM_URL = "obtainium://add/$REPO_URL"

    /** Web page that opens Obtainium, or explains it when it is not installed. */
    const val OBTAINIUM_FALLBACK_URL = "https://apps.obtainium.imranr.dev/redirect?r=$OBTAINIUM_URL"

    fun releaseUrl(tag: String): String =
        if (tag.isNotEmpty() && tag.all { it.isLetterOrDigit() || it in ".-_" }) "$RELEASES_URL/tag/$tag" else RELEASES_URL

    /** Release files are only taken from this repository, over HTTPS. */
    fun isReleaseFile(url: String): Boolean {
        val path = url.removePrefix("$RELEASES_URL/download/")
        return path != url && path.isNotBlank() && ".." !in path && path.none { it in "?#\\%" || it.isWhitespace() }
    }
}
