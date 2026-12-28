package com.tachibanalabs.accela.ui.state

import android.content.pm.PackageInstaller
import com.tachibanalabs.accela.data.update.ApkCheck
import com.tachibanalabs.accela.data.update.AppUpdateException
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.AppUpdateRepository
import com.tachibanalabs.accela.data.update.UpdateHttp
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.service.installOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The updater as the user sees it: silent check, notice, download, installer and its refusals. */
class AppUpdateCoordinatorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val apkBytes = ByteArray(1_000) { 3 }
    private val info = UpdateInfo("1.6.1", "v1.6.1", 17, "http://127.0.0.1:1/Accela.apk", ApkCheck.fingerprint(apkBytes), 1_000)

    private inner class FakePlatform : AppUpdatePlatform {
        override val versionCode = 16
        override val versionName = "1.6.0"
        var online = true
        var allowed = true
        var notifications = true
        var problem: AppUpdateFailure? = null
        var outcome = CompletableDeferred<InstallOutcome>()
        var permissionOpened = 0
        var installs = 0
        val notified = mutableListOf<String>()
        override fun online() = online
        override fun verify(apk: File, info: UpdateInfo) = problem
        override fun canInstall() = allowed
        override fun openInstallPermission(): Boolean {
            permissionOpened++
            return true
        }
        override suspend fun install(apk: File): InstallOutcome {
            installs++
            return outcome.await()
        }
        override fun canNotify() = notifications
        override fun notify(info: UpdateInfo) {
            notified += info.tag
        }
        override fun cancelNotification() = Unit
        override fun engineVersion() = "1.1.0"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val state = MutableStateFlow(AppUiState())
    private val platform = FakePlatform()
    private var latest: () -> UpdateInfo? = { info }
    private var asked = 0
    private var settings = AppSettings()
    private var gameRunning = false
    private var now = 100L * 24 * 60 * 60 * 1000

    private fun coordinator(): AppUpdateCoordinator = AppUpdateCoordinator(
        scope = scope,
        state = state,
        repository = AppUpdateRepository(
            source = {
                asked++
                latest()
            },
            recordFile = File(tmp.root, "app_update.json"),
            apkDir = File(tmp.root, "apk"),
            http = UpdateHttp("test"),
            scope = scope,
            clock = { now },
            io = Dispatchers.Default,
        ),
        platform = platform,
        savedSettings = { settings },
        gameJobRunning = { gameRunning },
        log = { _, _ -> },
        clock = { now },
        io = Dispatchers.Default,
    )

    /** What a finished download leaves on disk: the transfer itself is tested with the repository. */
    private fun putApk() = File(tmp.root, "apk").apply { mkdirs() }.resolve("accela-${info.sha256!!.take(16)}.apk").writeBytes(apkBytes)

    /** An update that was found and downloaded. Leftovers of unknown versions are deleted, so the APK comes second. */
    private suspend fun downloaded(): AppUpdateCoordinator {
        val updates = coordinator()
        updates.check()
        await(AppUpdatePhase.Available)
        putApk()
        updates.check()
        await(AppUpdatePhase.Downloaded)
        return updates
    }

    @After
    fun tearDown() = scope.cancel()

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }
    private suspend fun await(phase: AppUpdatePhase) = state.map { it.appUpdate.phase }.first { it == phase }
    private suspend fun settle() = delay(150)
    private val phase get() = state.value.appUpdate.phase

    @Test
    fun `opening the app finds the update once and tells once`() = test {
        val updates = coordinator()
        updates.onForeground()
        await(AppUpdatePhase.Available)
        settle()
        assertEquals(listOf("v1.6.1"), platform.notified)
        updates.onForeground()
        settle()
        assertEquals("not twice a day", 1, asked)
        now += 25L * 60 * 60 * 1000
        updates.onForeground()
        settle()
        assertEquals(2, asked)
        assertEquals("the same version is not announced again", 1, platform.notified.size)
        assertEquals("1.1.0", state.value.appUpdate.engineVersion)
    }

    @Test
    fun `a silent check says nothing when it can't or may not run`() = test {
        platform.online = false
        val updates = coordinator()
        updates.onForeground()
        settle()
        assertEquals(0, asked)
        platform.online = true
        settings = AppSettings(autoCheckUpdates = false)
        updates.onForeground()
        settle()
        assertEquals(0, asked)
        settings = AppSettings()
        latest = { throw AppUpdateException(AppUpdateFailure.OFFLINE, "offline") }
        updates.onForeground()
        settle()
        assertEquals(1, asked)
        assertEquals(AppUpdatePhase.Idle, phase)
    }

    @Test
    fun `no notification when switched off or blocked by android`() = test {
        settings = AppSettings(notifyUpdates = false)
        val updates = coordinator()
        updates.onForeground()
        await(AppUpdatePhase.Available)
        settle()
        assertTrue(platform.notified.isEmpty())
        settings = AppSettings()
        platform.notifications = false
        now += 25L * 60 * 60 * 1000
        updates.onForeground()
        settle()
        assertTrue(platform.notified.isEmpty())
    }

    @Test
    fun `a manual check shows its result, errors included`() = test {
        val updates = coordinator()
        latest = { throw AppUpdateException(AppUpdateFailure.OFFLINE, "offline") }
        updates.check()
        await(AppUpdatePhase.Failed(AppUpdateFailure.OFFLINE, AppUpdateStep.CHECK))
        latest = { null }
        updates.retry()
        await(AppUpdatePhase.UpToDate)
        assertNull(state.value.appUpdate.latest)
        latest = { info.copy(versionCode = 16) }
        updates.check()
        state.first { it.appUpdate.latest != null }
        assertFalse(state.value.appUpdate.available)
        latest = { info }
        updates.check()
        await(AppUpdatePhase.Available)
        settle()
        assertTrue("the user is already looking at it", platform.notified.isEmpty())
    }

    @Test
    fun `a downloaded update is installed after a tap and can be declined`() = test {
        val updates = downloaded()
        gameRunning = true
        updates.install()
        settle()
        assertEquals("installing closes the app", 0, platform.installs)
        gameRunning = false
        updates.install()
        await(AppUpdatePhase.Installing)
        platform.outcome.complete(InstallOutcome.Dismissed)
        await(AppUpdatePhase.Downloaded)
        assertEquals(1, platform.installs)
    }

    @Test
    fun `an apk with another signature never reaches the installer`() = test {
        val updates = downloaded()
        platform.problem = AppUpdateFailure.SIGNATURE
        updates.install()
        await(AppUpdatePhase.Failed(AppUpdateFailure.SIGNATURE, AppUpdateStep.DOWNLOAD))
        assertEquals(0, platform.installs)
        assertEquals("deleted", 0, File(tmp.root, "apk").list().orEmpty().size)
    }

    @Test
    fun `the install permission continues by itself`() = test {
        platform.allowed = false
        val updates = downloaded()
        updates.install()
        await(AppUpdatePhase.Failed(AppUpdateFailure.PERMISSION, AppUpdateStep.INSTALL))
        updates.retry()
        assertEquals(1, platform.permissionOpened)
        updates.onResumed()
        settle()
        assertEquals("came back without allowing", 0, platform.installs)
        updates.retry()
        platform.allowed = true
        updates.onResumed()
        await(AppUpdatePhase.Installing)
        settle()
        assertEquals(1, platform.installs)
    }

    @Test
    fun `after the update the old one is forgotten`() = test {
        downloaded()
        settle()
        latest = { error("not asked") }
        state.value = AppUiState()
        val updated = object : AppUpdatePlatform by platform {
            override val versionCode = 17
            override val versionName = "1.6.1"
        }
        AppUpdateCoordinator(
            scope, state,
            AppUpdateRepository({ latest() }, File(tmp.root, "app_update.json"), File(tmp.root, "apk"), UpdateHttp("test"), scope, clock = { now }, io = Dispatchers.Default),
            updated, { settings }, { false }, { _, _ -> }, { now }, Dispatchers.Default,
        )
        await(AppUpdatePhase.UpToDate)
        settle()
        assertEquals(0, File(tmp.root, "apk").list().orEmpty().size)
    }

    @Test
    fun `events that don't fit the phase change nothing`() {
        val available = AppUpdateState().on(AppUpdateEvent.CheckDone(info, newer = true, atMs = 1))
        val downloading = available.on(AppUpdateEvent.DownloadStarted).on(AppUpdateEvent.DownloadProgress(250, 1_000))
        assertEquals(0.25f, (downloading.phase as AppUpdatePhase.Downloading).progress)
        assertEquals(downloading, downloading.on(AppUpdateEvent.CheckStarted))
        assertEquals(downloading, downloading.on(AppUpdateEvent.CheckDone(null, newer = false, atMs = 2)))
        assertEquals(AppUpdatePhase.Available, downloading.on(AppUpdateEvent.DownloadCancelled).phase)
        assertEquals("a late progress does not bring it back", available, available.on(AppUpdateEvent.DownloadProgress(1, 2)))
        assertEquals(available, available.on(AppUpdateEvent.InstallStarted))
        val unverifiable = AppUpdateState().on(AppUpdateEvent.CheckDone(info.copy(sha256 = null), newer = true, atMs = 1))
        assertEquals(unverifiable, unverifiable.on(AppUpdateEvent.DownloadStarted))
    }

    @Test
    fun `installer answers`() {
        assertEquals(InstallOutcome.Success, installOutcome(PackageInstaller.STATUS_SUCCESS))
        assertEquals(InstallOutcome.Dismissed, installOutcome(PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals(InstallOutcome.Failed(AppUpdateFailure.SPACE), installOutcome(PackageInstaller.STATUS_FAILURE_STORAGE))
        assertEquals(InstallOutcome.Failed(AppUpdateFailure.SIGNATURE), installOutcome(PackageInstaller.STATUS_FAILURE_CONFLICT))
        assertEquals(InstallOutcome.Failed(AppUpdateFailure.INSTALL), installOutcome(PackageInstaller.STATUS_FAILURE_BLOCKED))
    }
}
