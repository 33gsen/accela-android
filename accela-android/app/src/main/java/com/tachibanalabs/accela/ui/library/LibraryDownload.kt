package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.data.steamHeaderUrl
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.util.StoragePaths

/**
 * The job that is writing one of the Library's folders. A scan only sees files, and they are there
 * long before the game is: what the card says while this exists comes from here.
 */
data class LibraryDownload(
    val path: String,
    val name: String,
    val appId: String?,
    val stage: Stage,
    /** 0..100 while [Stage.DOWNLOADING]. Whole numbers, so the Library isn't redrawn on every tick. */
    val percent: Int? = null,
    val sizeBytes: Long = 0L,
    val isUpdate: Boolean = false,
    /** Only DLC going into or out of an installed game. */
    val dlcOnly: Boolean = false,
) {
    enum class Stage {
        DOWNLOADING,

        /** Before the first byte, and after the last one while the game is made ready. */
        PREPARING,

        /** It stopped, and what it had written is being removed. */
        CLEANING,
    }

    companion object {
        fun from(state: AppUiState): LibraryDownload? =
            state.activeJob?.let(::of) ?: state.closingJob?.let(::of)

        private fun of(job: QueueJob): LibraryDownload? {
            val folder = job.folder ?: return null
            val stage = when (job.status) {
                JobStatus.FAILED, JobStatus.CANCELLED ->
                    // A game that was already there keeps its files: the scan has the answer, once the
                    // DLC that didn't make it is out of the folder.
                    if (job.folderIsNew || job.changesDlc) Stage.CLEANING else return null
                else -> if (job.phase == JobPhase.BAIXANDO && job.progress != null) Stage.DOWNLOADING else Stage.PREPARING
            }
            return LibraryDownload(
                path = folder,
                name = job.displayName.ifBlank { folder.substringAfterLast('/') },
                appId = job.appId?.takeIf { it.isNotBlank() },
                stage = stage,
                percent = job.progress?.takeIf { stage == Stage.DOWNLOADING }?.let { (it * 100).toInt().coerceIn(0, 100) },
                sizeBytes = job.totalBytes,
                isUpdate = job.isUpdate,
                dlcOnly = job.isDlcOnly,
            )
        }
    }
}

/** The scanned games with the running download on top: its folder may not have been scanned yet. */
internal fun LibraryUiState.withDownload(): LibraryUiState {
    val running = download ?: return this
    if (cardMissing || !accessible) return this
    val folder = StoragePaths.resolvePrimaryAlias(running.path)
    if (folder.substringBeforeLast('/') != StoragePaths.resolvePrimaryAlias(root)) return this
    val scanned = games.any { StoragePaths.resolvePrimaryAlias(it.path) == folder }
    return copy(
        games = if (scanned) {
            games.map { if (StoragePaths.resolvePrimaryAlias(it.path) == folder) it.during(running) else it }
        } else {
            // The path the next scan will find it at: the card stays the same card.
            val path = "${root.trimEnd('/')}/${folder.substringAfterLast('/')}"
            games + LibraryGameUi(id = path, name = running.name, path = path).during(running)
        },
    )
}

private fun LibraryGameUi.during(running: LibraryDownload): LibraryGameUi {
    val id = appId ?: running.appId
    return copy(
        download = running,
        ready = false,
        appId = id,
        headerUrl = headerUrl ?: id?.let(::steamHeaderUrl),
        // What is known about an installed game stays; a new one only has what its job knows.
        name = if (hasMeta) name else running.name,
        sizeBytes = if (!hasMeta && running.sizeBytes > 0L) running.sizeBytes else sizeBytes,
    )
}
