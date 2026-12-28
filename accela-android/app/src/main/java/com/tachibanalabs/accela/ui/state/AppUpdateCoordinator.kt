package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.update.AppUpdatePolicy
import com.tachibanalabs.accela.data.update.AppUpdateRepository
import com.tachibanalabs.accela.data.update.AppUpdateException
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.data.update.UpdateRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** How Android's installer answered. */
sealed interface InstallOutcome {
    data object Success : InstallOutcome
    data object Dismissed : InstallOutcome
    data class Failed(val kind: AppUpdateFailure) : InstallOutcome
}

/** The Android side of the updater (a fake in tests). */
interface AppUpdatePlatform {
    val versionCode: Int
    val versionName: String

    fun online(): Boolean

    /** Blocking. Null = the APK is what was published and signed like this app. */
    fun verify(apk: File, info: UpdateInfo): AppUpdateFailure?

    /** "Install unknown apps" for ACCELA. */
    fun canInstall(): Boolean
    fun openInstallPermission(): Boolean

    /** Hands a verified APK to Android, which asks the user. Suspends until there is an answer. */
    suspend fun install(apk: File): InstallOutcome

    fun canNotify(): Boolean
    fun notify(info: UpdateInfo)
    fun cancelNotification()
    fun engineVersion(): String?
}

/**
 * ACCELA's own updates. A silent check runs when the app is opened (at most once a day) and only
 * ever adds a discreet notice; downloading and installing start from a tap, and Android always
 * asks before replacing the app.
 */
class AppUpdateCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    private val repository: AppUpdateRepository,
    private val platform: AppUpdatePlatform,
    /** Read from disk: right after launch the state still holds the defaults. */
    private val savedSettings: suspend () -> AppSettings,
    /** Installing closes the app, so it waits for a game that is being downloaded. */
    private val gameJobRunning: () -> Boolean,
    private val log: (LogLevel, String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private var lastSilentTryMs: Long? = null
    private var silentJob: Job? = null
    private var downloadJob: Job? = null
    private var installJob: Job? = null
    private var foreground = false

    /** The user was sent to Android's settings to allow installs; continue once they are back. */
    private var awaitingPermission = false

    private val current: AppUpdateState get() = state.value.appUpdate

    private val restored: Job = scope.launch {
        val record = repository.record()
        val engine = withContext(io) { platform.engineVersion() }
        val done = record.takeIf { it.checkedAtMs > 0L }?.let { answer(it) }
        state.update { st ->
            val now = st.appUpdate
            // A check the user already started wins over what was on disk.
            st.copy(appUpdate = (if (done != null && now.phase == AppUpdatePhase.Idle) now.on(done) else now).copy(engineVersion = engine))
        }
        if (!current.available) forgetUpdate()
    }

    private suspend fun answer(record: UpdateRecord): AppUpdateEvent.CheckDone {
        val latest = record.latest
        val newer = latest?.isNewerThan(platform.versionCode, platform.versionName) == true
        return AppUpdateEvent.CheckDone(
            latest = latest,
            newer = newer,
            atMs = record.checkedAtMs,
            downloaded = newer && latest != null && latest.installable && repository.downloaded(latest) != null,
        )
    }

    /** Nothing to install (any more): e.g. first start after an update. */
    private suspend fun forgetUpdate() {
        platform.cancelNotification()
        withContext(io) { repository.clearDownloads() }
    }

    private fun send(event: AppUpdateEvent) = state.update { it.copy(appUpdate = it.appUpdate.on(event)) }

    // ---- app lifecycle --------------------------------------------------------------------------

    fun onForeground() {
        foreground = true
        if (silentJob?.isActive != true) silentJob = scope.launch { checkSilently() }
    }

    fun onBackground() {
        foreground = false
    }

    /** Back from another screen of Android (its settings or its installer). */
    fun onResumed() {
        if (awaitingPermission) {
            awaitingPermission = false
            if (platform.canInstall()) install()
        } else if (current.phase == AppUpdatePhase.Installing) {
            // Accepted = Android is about to close ACCELA. Otherwise nothing more may ever come.
            scope.launch {
                delay(INSTALLER_GRACE_MS)
                stopWaiting()
            }
        }
    }

    // ---- check ----------------------------------------------------------------------------------

    private suspend fun checkSilently() {
        restored.join()
        val settings = savedSettings()
        val now = clock()
        if (!AppUpdatePolicy.shouldAutoCheck(settings.autoCheckUpdates, platform.online(), current.checkedAtMs ?: 0L, lastSilentTryMs, now)) return
        if (current.busy) return
        lastSilentTryMs = now
        val check = repository.check()
        if (check.failure != null) {
            log(LogLevel.INFO, "update check: ${check.failure}")
            return
        }
        send(answer(check.record))
        afterCheck()
        val latest = current.latest
        if (AppUpdatePolicy.shouldNotify(savedSettings().notifyUpdates, platform.canNotify(), latest, check.record.notifiedTag, current.available)) {
            platform.notify(latest!!)
            repository.markNotified(latest.tag)
        }
    }

    fun check() {
        if (current.busy) return
        send(AppUpdateEvent.CheckStarted)
        scope.launch {
            restored.join()
            val check = repository.check()
            if (check.failure != null) {
                log(LogLevel.WARN, "update check: ${check.failure}")
                send(AppUpdateEvent.CheckFailed(check.failure))
                return@launch
            }
            send(answer(check.record))
            afterCheck()
            // The user is looking at it: a notification about the same version would be noise.
            current.latest?.takeIf { current.available }?.let { repository.markNotified(it.tag) }
        }
    }

    private suspend fun afterCheck() {
        val st = current
        if (st.available) log(LogLevel.INFO, "update available: ${st.latest?.tag}") else forgetUpdate()
    }

    fun onNotifyChanged(enabled: Boolean) {
        if (!enabled) platform.cancelNotification()
    }

    // ---- download and install -------------------------------------------------------------------

    fun download() {
        val info = current.latest ?: return
        send(AppUpdateEvent.DownloadStarted)
        if (current.phase !is AppUpdatePhase.Downloading) return
        downloadJob = scope.launch {
            try {
                var shown = 0L
                val apk = repository.download(info) { done, total ->
                    // Called for every 64 KB: the bar needs far fewer steps.
                    if (done - shown >= PROGRESS_STEP || done == total) {
                        shown = done
                        send(AppUpdateEvent.DownloadProgress(done, total))
                    }
                }
                withContext(io) { platform.verify(apk, info) }?.let { problem ->
                    withContext(io) { repository.clearDownloads() }
                    throw AppUpdateException(problem, "APK refused")
                }
                send(AppUpdateEvent.DownloadDone)
                log(LogLevel.OK, "update ${info.tag} downloaded and verified")
                // Android blocks windows opened from the background; the button stays there.
                if (foreground && !gameJobRunning()) install()
            } catch (c: CancellationException) {
                throw c
            } catch (e: AppUpdateException) {
                log(LogLevel.ERROR, "update ${info.tag}: ${e.kind} (${e.message})")
                send(AppUpdateEvent.DownloadFailed(e.kind))
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        send(AppUpdateEvent.DownloadCancelled)
    }

    fun install() {
        if (gameJobRunning()) return
        val info = current.latest ?: return
        send(AppUpdateEvent.InstallStarted)
        if (current.phase != AppUpdatePhase.Installing) return
        installJob?.cancel()
        installJob = scope.launch {
            val apk = repository.downloaded(info)
            // Checked again here: the file may have been on disk since another day.
            val problem = if (apk == null) AppUpdateFailure.HASH else withContext(io) { platform.verify(apk, info) }
            if (problem != null || apk == null) {
                withContext(io) { repository.clearDownloads() }
                send(AppUpdateEvent.InstallFailed(problem ?: AppUpdateFailure.HASH))
                return@launch
            }
            if (!platform.canInstall()) {
                send(AppUpdateEvent.InstallFailed(AppUpdateFailure.PERMISSION))
                return@launch
            }
            when (val outcome = platform.install(apk)) {
                InstallOutcome.Success -> forgetUpdate()
                InstallOutcome.Dismissed -> send(AppUpdateEvent.InstallDismissed)
                is InstallOutcome.Failed -> {
                    log(LogLevel.ERROR, "update ${info.tag}: installer ${outcome.kind}")
                    send(AppUpdateEvent.InstallFailed(outcome.kind))
                }
            }
        }
    }

    /** Android's installer was left without an answer: give the button back. */
    private fun stopWaiting() {
        if (current.phase != AppUpdatePhase.Installing) return
        installJob?.cancel()
        send(AppUpdateEvent.InstallDismissed)
    }

    fun allowInstalls() {
        awaitingPermission = platform.openInstallPermission()
    }

    fun retry() {
        val failed = current.phase as? AppUpdatePhase.Failed ?: return
        when {
            failed.step == AppUpdateStep.CHECK -> check()
            failed.kind == AppUpdateFailure.PERMISSION && !platform.canInstall() -> allowInstalls()
            failed.step == AppUpdateStep.INSTALL -> install()
            else -> download()
        }
    }

    private companion object {
        const val PROGRESS_STEP = 512L * 1024
        const val INSTALLER_GRACE_MS = 30_000L
    }
}
