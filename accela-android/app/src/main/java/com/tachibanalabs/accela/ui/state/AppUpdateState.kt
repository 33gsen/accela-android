package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.BundledNotes
import com.tachibanalabs.accela.data.update.UpdateInfo

/** What an error interrupted, so "Try again" repeats the right thing. */
enum class AppUpdateStep { CHECK, DOWNLOAD, INSTALL }

sealed interface AppUpdatePhase {
    data object Idle : AppUpdatePhase
    data object Checking : AppUpdatePhase
    data object UpToDate : AppUpdatePhase
    data object Available : AppUpdatePhase
    data class Downloading(val doneBytes: Long = 0L, val totalBytes: Long? = null) : AppUpdatePhase {
        val progress: Float? get() = totalBytes?.takeIf { it > 0 }?.let { (doneBytes.toFloat() / it).coerceIn(0f, 1f) }
    }

    /** On disk; checked again right before it is installed. */
    data object Downloaded : AppUpdatePhase

    /** Checking the APK and waiting for Android's installer. */
    data object Installing : AppUpdatePhase
    data class Failed(val kind: AppUpdateFailure, val step: AppUpdateStep) : AppUpdatePhase
}

/** What ACCELA says about itself on the whole main screen. */
enum class AppUpdateMoment { WHATS_NEW, UPDATE }

data class AppUpdateState(
    val phase: AppUpdatePhase = AppUpdatePhase.Idle,
    /** Latest published release, newer than this app or not. */
    val latest: UpdateInfo? = null,
    val newer: Boolean = false,
    val checkedAtMs: Long? = null,
    val engineVersion: String? = null,
    /** On screen now. The phase goes on without it: closing it never stops a download. */
    val moment: AppUpdateMoment? = null,
    /** Wants to be on screen as soon as it interrupts nothing. */
    val waiting: AppUpdateMoment? = null,
    /** "What's new" of the running version. */
    val ownNotes: BundledNotes? = null,
) {
    /** Something to install: drives the discreet mark in Settings. */
    val available: Boolean get() = newer && latest != null

    /**
     * Updates aren't optional. The way out is only there while it can't be done: a game is being
     * downloaded, something went wrong that isn't the user's answer to give, or only GitHub has it.
     */
    fun canPutOff(gameJobRunning: Boolean): Boolean =
        latest?.installable != true || gameJobRunning || (phase as? AppUpdatePhase.Failed)?.let { it.kind != AppUpdateFailure.PERMISSION } == true

    val busy: Boolean
        get() = phase == AppUpdatePhase.Checking || phase is AppUpdatePhase.Downloading || phase == AppUpdatePhase.Installing
}

sealed interface AppUpdateEvent {
    /** Silent checks never send this: they change nothing until there is an answer. */
    data object CheckStarted : AppUpdateEvent
    data class CheckDone(val latest: UpdateInfo?, val newer: Boolean, val atMs: Long, val downloaded: Boolean = false) : AppUpdateEvent
    data class CheckFailed(val kind: AppUpdateFailure) : AppUpdateEvent
    data object DownloadStarted : AppUpdateEvent
    data class DownloadProgress(val doneBytes: Long, val totalBytes: Long?) : AppUpdateEvent
    data object DownloadCancelled : AppUpdateEvent
    data class DownloadFailed(val kind: AppUpdateFailure) : AppUpdateEvent
    data object DownloadDone : AppUpdateEvent
    data object InstallStarted : AppUpdateEvent

    /** Closed or declined in Android's installer: not an error, the APK is still there. */
    data object InstallDismissed : AppUpdateEvent
    data class InstallFailed(val kind: AppUpdateFailure) : AppUpdateEvent
}

/** Every phase change of the updater. An event that doesn't fit the current phase changes nothing. */
fun AppUpdateState.on(event: AppUpdateEvent): AppUpdateState = when (event) {
    AppUpdateEvent.CheckStarted -> if (busy) this else copy(phase = AppUpdatePhase.Checking)

    is AppUpdateEvent.CheckDone ->
        if (phase is AppUpdatePhase.Downloading || phase == AppUpdatePhase.Installing) this
        else copy(
            latest = event.latest,
            newer = event.newer,
            checkedAtMs = event.atMs,
            phase = when {
                !event.newer -> AppUpdatePhase.UpToDate
                event.downloaded -> AppUpdatePhase.Downloaded
                else -> AppUpdatePhase.Available
            },
            // The release was taken back: there is nothing left to offer.
            moment = moment.takeIf { event.newer || it != AppUpdateMoment.UPDATE },
            waiting = waiting.takeIf { event.newer || it != AppUpdateMoment.UPDATE },
        )

    is AppUpdateEvent.CheckFailed ->
        if (phase == AppUpdatePhase.Checking) copy(phase = AppUpdatePhase.Failed(event.kind, AppUpdateStep.CHECK)) else this

    AppUpdateEvent.DownloadStarted ->
        if (busy || !available || latest?.installable != true) this else copy(phase = AppUpdatePhase.Downloading(0L, latest.size))

    is AppUpdateEvent.DownloadProgress ->
        if (phase is AppUpdatePhase.Downloading) copy(phase = AppUpdatePhase.Downloading(event.doneBytes, event.totalBytes)) else this

    AppUpdateEvent.DownloadCancelled -> if (phase is AppUpdatePhase.Downloading) copy(phase = AppUpdatePhase.Available) else this

    is AppUpdateEvent.DownloadFailed ->
        if (phase is AppUpdatePhase.Downloading) copy(phase = AppUpdatePhase.Failed(event.kind, AppUpdateStep.DOWNLOAD)) else this

    AppUpdateEvent.DownloadDone -> if (phase is AppUpdatePhase.Downloading) copy(phase = AppUpdatePhase.Downloaded) else this

    AppUpdateEvent.InstallStarted ->
        if (phase == AppUpdatePhase.Downloaded || (phase as? AppUpdatePhase.Failed)?.step == AppUpdateStep.INSTALL) {
            copy(phase = AppUpdatePhase.Installing)
        } else {
            this
        }

    AppUpdateEvent.InstallDismissed -> if (phase == AppUpdatePhase.Installing) copy(phase = AppUpdatePhase.Downloaded) else this

    is AppUpdateEvent.InstallFailed ->
        if (phase == AppUpdatePhase.Installing) copy(
            phase = AppUpdatePhase.Failed(
                event.kind,
                // A bad APK was deleted: trying again means downloading it again.
                if (event.kind == AppUpdateFailure.HASH || event.kind == AppUpdateFailure.SIGNATURE) AppUpdateStep.DOWNLOAD else AppUpdateStep.INSTALL,
            ),
        ) else this
}

/**
 * Whether the main screen can give way to a moment that opens by itself: not over something the user
 * opened or is typing, nor in the middle of a game's download. It waits and opens afterwards.
 */
fun quietForMoment(screenPushed: Boolean, detailOpen: Boolean, sheetOpen: Boolean, typing: Boolean, downloading: Boolean): Boolean =
    !screenPushed && !detailOpen && !sheetOpen && !typing && !downloading
