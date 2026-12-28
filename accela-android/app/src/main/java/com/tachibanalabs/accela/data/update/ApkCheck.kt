package com.tachibanalabs.accela.data.update

import java.io.File
import java.security.MessageDigest

/** What an APK says about itself. [signers] are SHA-256 fingerprints of its signing certificates. */
data class ApkIdentity(val packageName: String, val versionCode: Long, val signers: Set<String>)

/** Everything a downloaded APK must pass before it reaches the installer. */
object ApkCheck {

    /** Null = safe to hand to Android. */
    fun problem(expectedSha256: String?, actualSha256: String, installed: ApkIdentity?, candidate: ApkIdentity?): AppUpdateFailure? = when {
        expectedSha256 == null || !expectedSha256.equals(actualSha256, ignoreCase = true) -> AppUpdateFailure.HASH
        installed == null || candidate == null -> AppUpdateFailure.SIGNATURE
        candidate.packageName != installed.packageName -> AppUpdateFailure.SIGNATURE
        !sameSigners(installed.signers, candidate.signers) -> AppUpdateFailure.SIGNATURE
        // The release is labelled as newer than it is: Android would refuse it, or change nothing.
        candidate.versionCode <= installed.versionCode -> AppUpdateFailure.INSTALL
        else -> null
    }

    /** Unknown is never a match. */
    fun sameSigners(installed: Set<String>, candidate: Set<String>): Boolean = installed.isNotEmpty() && installed == candidate

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    fun fingerprint(certificate: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(certificate).toHex()
}
