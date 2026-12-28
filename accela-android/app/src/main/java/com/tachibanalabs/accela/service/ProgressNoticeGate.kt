package com.tachibanalabs.accela.service

/** What the progress notification says. */
data class ProgressNotice(
    val jobId: String,
    val title: String,
    val progress: Float?,
    val detail: String,
    val notificationsEnabled: Boolean,
)

/**
 * Decides whether a progress tick is worth a trip to the download service. The service already
 * redraws the notification only for a new detail, a new whole percent or once a second; asking the
 * same question before `startService` saves the Intent and the binder call on the main thread.
 */
class ProgressNoticeGate(
    private val clock: () -> Long,
    private val everyMs: Long = 1_000L,
) {
    private var last: ProgressNotice? = null
    private var lastAtMs = 0L

    fun shouldSend(next: ProgressNotice): Boolean {
        val before = last
        val now = clock()
        val news = before == null ||
            before.jobId != next.jobId ||
            before.title != next.title ||
            before.detail != next.detail ||
            before.notificationsEnabled != next.notificationsEnabled ||
            percent(before.progress) != percent(next.progress)
        if (!news && now - lastAtMs < everyMs) return false
        last = next
        lastAtMs = now
        return true
    }

    /** A new run always reports its first tick, even when it looks like the previous one's last. */
    fun reset() {
        last = null
    }

    private fun percent(progress: Float?): Int = progress?.takeIf { !it.isNaN() }?.let { (it * 100).toInt() } ?: -1
}
