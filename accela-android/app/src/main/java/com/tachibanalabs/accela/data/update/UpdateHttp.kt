package com.tachibanalabs.accela.data.update

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Where the latest release comes from (a fake in tests). */
fun interface ReleaseSource {
    /** Null = nothing published. Throws [AppUpdateException]. */
    suspend fun latest(): UpdateInfo?
}

/**
 * GitHub, over a client of its own: nothing from the Hubcap session can reach it, and it never
 * follows a redirect out of HTTPS.
 */
class UpdateHttp(versionName: String, client: OkHttpClient = OkHttpClient()) {
    private val userAgent = "ACCELA-Android/$versionName"
    private val http = client.newBuilder()
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    private val quick = http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()

    /** Null = 404. */
    suspend fun text(url: String, maxBytes: Long = MAX_TEXT): String? = run(quick, url) { response, _ ->
        when {
            response.code == 404 -> null
            !response.isSuccessful -> throw AppUpdateException(AppUpdateFailure.SERVER, "HTTP ${response.code}")
            else -> {
                val source = response.body.source()
                if (source.request(maxBytes + 1)) throw AppUpdateException(AppUpdateFailure.SERVER, "Answer too large")
                source.readUtf8()
            }
        }
    }

    /**
     * Streams [url] into [target] and returns its SHA-256. A transfer that fails, is cancelled or
     * goes over [maxBytes] leaves no file behind.
     */
    suspend fun download(url: String, target: File, maxBytes: Long?, onProgress: (done: Long, total: Long?) -> Unit): String =
        run(http, url) { response, active ->
            var complete = false
            try {
                if (!response.isSuccessful) throw AppUpdateException(AppUpdateFailure.SERVER, "HTTP ${response.code}")
                val total = maxBytes ?: response.body.contentLength().takeIf { it > 0 }
                val digest = MessageDigest.getInstance("SHA-256")
                var done = 0L
                response.body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!active()) throw IOException("Cancelled")
                            val read = input.read(buffer)
                            if (read < 0) break
                            done += read
                            if (maxBytes != null && done > maxBytes) throw AppUpdateException(AppUpdateFailure.HASH, "Larger than published")
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            onProgress(done, total)
                        }
                    }
                }
                digest.digest().toHex().also { complete = true }
            } finally {
                if (!complete) target.delete()
            }
        }

    private suspend fun <T> run(client: OkHttpClient, url: String, read: (Response, active: () -> Boolean) -> T): T =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(Request.Builder().url(url).header("User-Agent", userAgent).build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(AppUpdateException(AppUpdateFailure.OFFLINE, "Could not reach GitHub", e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use { read(it) { cont.isActive } } }
                    if (!cont.isActive) return
                    result.fold(
                        onSuccess = { cont.resume(it) },
                        onFailure = { t ->
                            cont.resumeWithException(t as? AppUpdateException ?: AppUpdateException(AppUpdateFailure.OFFLINE, "Connection dropped", t))
                        },
                    )
                }
            })
        }

    private companion object {
        const val MAX_TEXT = 512L * 1024
    }
}

/** `latest.json` first, then the GitHub API when it is missing, unreadable or unreachable. */
class GitHubReleases(
    private val http: UpdateHttp,
    private val latestJsonUrl: String = AppUpdateConfig.LATEST_JSON_URL,
    private val apiUrl: String = AppUpdateConfig.API_LATEST_URL,
    private val sumsUrl: (String) -> String = { it },
) : ReleaseSource {

    override suspend fun latest(): UpdateInfo? {
        try {
            http.text(latestJsonUrl)?.let(AppUpdateCodec::latestJson)?.let { return it }
        } catch (_: AppUpdateException) {
            // The API may still answer.
        }
        val body = http.text(apiUrl) ?: return null
        val (info, sums) = AppUpdateCodec.githubRelease(body)
            ?: throw AppUpdateException(AppUpdateFailure.SERVER, "Unreadable release")
        if (info.sha256 != null || info.apkUrl == null || sums == null) return info
        val sha = try {
            http.text(sumsUrl(sums))?.let(AppUpdateCodec::sha256Sums)
        } catch (_: AppUpdateException) {
            null
        }
        return info.copy(sha256 = sha)
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
