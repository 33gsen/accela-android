package com.tachibanalabs.accela.data.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** The answer to a check. After a failure [record] is still the last good one. */
data class UpdateCheck(val record: UpdateRecord, val failure: AppUpdateFailure? = null)

/**
 * The latest release and its verified APK. The last answer is kept on disk, so an offline start
 * still knows about it, and two checks at once share one request. Nothing here throws except
 * [download].
 */
class AppUpdateRepository(
    private val source: ReleaseSource,
    private val recordFile: File,
    private val apkDir: File,
    private val http: UpdateHttp,
    private val scope: CoroutineScope,
    private val freeBytes: (File) -> Long = { it.usableSpace },
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var record: UpdateRecord? = null
    private var running: Deferred<UpdateCheck>? = null

    suspend fun record(): UpdateRecord = lock.withLock { loaded() }

    suspend fun check(): UpdateCheck {
        val job = lock.withLock {
            running?.takeIf { it.isActive } ?: scope.async { fetch() }.also { running = it }
        }
        return job.await()
    }

    private suspend fun fetch(): UpdateCheck {
        val latest = try {
            source.latest()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            return UpdateCheck(record(), (t as? AppUpdateException)?.kind ?: AppUpdateFailure.SERVER)
        }
        return UpdateCheck(change { it.copy(checkedAtMs = clock(), latest = latest) })
    }

    suspend fun markNotified(tag: String) {
        change { it.copy(notifiedTag = tag) }
    }

    suspend fun markDismissed(tag: String) {
        change { it.copy(dismissedTag = tag) }
    }

    /** "What's new" of [versionCode] doesn't open by itself again. */
    suspend fun markSeen(versionCode: Int) {
        change { it.copy(seenVersionCode = maxOf(versionCode, it.seenVersionCode ?: 0)) }
    }

    /** The APK downloaded earlier for [info], if it is still there. Checked again before installing. */
    suspend fun downloaded(info: UpdateInfo): File? = withContext(io) {
        apkFile(info).takeIf { it.isFile && (info.size == null || it.length() == info.size) }
    }

    /** Streams the APK and compares its SHA-256. Reuses a good one. Throws [AppUpdateException]. */
    suspend fun download(info: UpdateInfo, onProgress: (done: Long, total: Long?) -> Unit): File = withContext(io) {
        val url = info.apkUrl ?: throw AppUpdateException(AppUpdateFailure.SERVER, "No APK in this release")
        val expected = info.sha256 ?: throw AppUpdateException(AppUpdateFailure.HASH, "No SHA-256 in this release")
        val target = apkFile(info)
        if (target.isFile && ApkCheck.sha256(target) == expected) return@withContext target
        clearDownloads()
        apkDir.mkdirs()
        val free = freeBytes(apkDir)
        if (free > 0 && free < AppUpdatePolicy.requiredBytes(info.size ?: 0L)) {
            throw AppUpdateException(AppUpdateFailure.SPACE, "Not enough space")
        }
        // Its own name: a cancelled transfer may still be closing the previous one.
        val part = File(apkDir, "${target.name}.${System.nanoTime()}.part")
        val actual = http.download(url, part, info.size, onProgress)
        if (actual != expected) {
            part.delete()
            throw AppUpdateException(AppUpdateFailure.HASH, "SHA-256 does not match")
        }
        if (!part.renameTo(target)) {
            part.delete()
            throw AppUpdateException(AppUpdateFailure.SPACE, "Could not save the APK")
        }
        target
    }

    fun clearDownloads() {
        apkDir.listFiles()?.forEach { it.delete() }
    }

    private fun apkFile(info: UpdateInfo) = File(apkDir, "accela-${info.sha256.orEmpty().take(16)}.apk")

    private suspend fun change(edit: (UpdateRecord) -> UpdateRecord): UpdateRecord = lock.withLock {
        val next = edit(loaded())
        record = next
        withContext(io) { runCatching { save(next) } }
        next
    }

    private suspend fun loaded(): UpdateRecord = record ?: withContext(io) {
        runCatching { json.decodeFromString(UpdateRecord.serializer(), recordFile.readText()) }.getOrDefault(UpdateRecord())
    }.also { record = it }

    private fun save(value: UpdateRecord) {
        recordFile.parentFile?.mkdirs()
        val tmp = File(recordFile.path + ".tmp")
        tmp.writeText(json.encodeToString(UpdateRecord.serializer(), value))
        if (!tmp.renameTo(recordFile)) {
            tmp.copyTo(recordFile, overwrite = true)
            tmp.delete()
        }
    }
}
