package com.tachibanalabs.accela.ui.state

import android.content.pm.PackageInstaller
import com.tachibanalabs.accela.data.update.ApkCheck
import com.tachibanalabs.accela.data.update.AppUpdateException
import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.AppUpdateRepository
import com.tachibanalabs.accela.data.update.BundledNotes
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
import kotlinx.coroutines.withContext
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
import kotlin.coroutines.ContinuationInterceptor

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
        var updated = false
        var notes: BundledNotes? = BundledNotes("New", "Novo")
        override fun updatedBefore() = updated
        override fun bundledNotes() = notes
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val state = MutableStateFlow(AppUiState())
    private val platform = FakePlatform()
    private var latest: () -> UpdateInfo? = { info }
    private var asked = 0
    private var settings = AppSettings()
    private var gameRunning = false
    private var now = 100L * 24 * 60 * 60 * 1000

    private fun coordinator(platform: AppUpdatePlatform = this.platform): AppUpdateCoordinator = AppUpdateCoordinator(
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

    @Test
    fun `an answer from before this version was installed is not shown, and is asked again`() = test {
        // 1.6.0 found itself up to date an hour ago; then 1.6.3 was installed over it.
        latest = { info.copy(versionName = "1.6.0", tag = "v1.6.0", versionCode = 16) }
        coordinator().check()
        await(AppUpdatePhase.UpToDate)
        state.value = AppUiState()
        now += 60 * 60 * 1000
        latest = { info.copy(versionName = "1.6.3", tag = "v1.6.3", versionCode = 19) }
        val newer = object : AppUpdatePlatform by platform {
            override val versionCode = 19
            override val versionName = "1.6.3"
        }
        val updates = coordinator(newer)
        settle()
        assertEquals(AppUpdatePhase.Idle, phase)
        assertNull(state.value.appUpdate.latest)
        updates.onForeground()
        await(AppUpdatePhase.UpToDate)
        assertEquals("1.6.3" to 2, state.value.appUpdate.latest?.versionName to asked)
    }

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
        assertEquals("not again so soon", 1, asked)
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

    // ---- on screen ------------------------------------------------------------------------------

    private val moment get() = state.value.appUpdate.moment
    private val waiting get() = state.value.appUpdate.waiting
    private suspend fun awaitWaiting(moment: AppUpdateMoment) = state.map { it.appUpdate.waiting }.first { it == moment }

    /** A new process with the same files. */
    private suspend fun restart(code: Int = 16, name: String = "1.6.0"): AppUpdateCoordinator {
        settle()
        state.value = AppUiState()
        val installed = object : AppUpdatePlatform by platform {
            override val versionCode = code
            override val versionName = name
        }
        return coordinator(installed).also { settle() }
    }

    @Test
    fun `a new version stays on screen until it is installed`() = test {
        val updates = coordinator()
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        assertNull("the shell opens it when nothing is interrupted", moment)
        updates.openWaiting()
        assertEquals(AppUpdateMoment.UPDATE, moment)
        assertNull(waiting)
        updates.close()
        assertEquals("there is no later", AppUpdateMoment.UPDATE, moment)

        val again = restart()
        again.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        assertEquals("known without asking again", 1, asked)
    }

    @Test
    fun `without a connection people can use the app they have`() = test {
        coordinator().onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        platform.online = false
        val updates = restart()
        updates.onForeground()
        settle()
        assertTrue(state.value.appUpdate.available)
        assertNull(waiting)
        platform.online = true
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
    }

    @Test
    fun `it gives way to a game's download and comes back after it`() = test {
        val updates = coordinator()
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        updates.openWaiting()
        gameRunning = true
        updates.close()
        assertNull(moment)
        assertEquals("the shell waits for the download to end", AppUpdateMoment.UPDATE, waiting)
    }

    @Test
    fun `an update that was never closed is still offered after a restart`() = test {
        coordinator().onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        latest = { error("not asked again today") }
        val again = restart()
        assertNull(waiting)
        again.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        assertEquals(1, asked)
    }

    @Test
    fun `a release that only GitHub has can be put off`() = test {
        latest = { info.copy(sha256 = null) }
        val updates = coordinator()
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        updates.openWaiting()
        updates.close()
        assertNull(moment)
        val again = restart()
        again.onForeground()
        settle()
        assertNull("it does not open by itself again", waiting)
        again.onNotificationOpened()
        awaitWaiting(AppUpdateMoment.UPDATE)
    }

    @Test
    fun `nothing opens without an update`() = test {
        latest = { info.copy(versionCode = 16) }
        val updates = coordinator()
        updates.check()
        await(AppUpdatePhase.UpToDate)
        updates.onNotificationOpened()
        updates.openUpdate()
        settle()
        assertNull(waiting)
        assertNull(moment)
    }

    @Test
    fun `an update that fails lets the person in until the next visit`() = test {
        val updates = coordinator()
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
        // In one turn of the coordinator's dispatcher: the transfer can't fail in between.
        withContext(scope.coroutineContext[ContinuationInterceptor]!!) {
            updates.openWaiting()
            updates.download()
            updates.close()
            assertTrue(phase is AppUpdatePhase.Downloading)
            assertEquals("still on screen", AppUpdateMoment.UPDATE, moment)
        }
        await(AppUpdatePhase.Failed(AppUpdateFailure.OFFLINE, AppUpdateStep.DOWNLOAD))
        updates.close()
        settle()
        assertNull(moment)
        assertNull(waiting)
        updates.onBackground()
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
    }

    @Test
    fun `saying no to the installer leaves the update there`() = test {
        val updates = downloaded()
        settle()
        updates.openUpdate()
        updates.install()
        await(AppUpdatePhase.Installing)
        platform.outcome.complete(InstallOutcome.Dismissed)
        await(AppUpdatePhase.Downloaded)
        updates.close()
        assertEquals(AppUpdateMoment.UPDATE, moment)
        platform.outcome = CompletableDeferred()
        updates.install()
        await(AppUpdatePhase.Installing)
        platform.outcome.complete(InstallOutcome.Failed(AppUpdateFailure.INSTALL))
        await(AppUpdatePhase.Failed(AppUpdateFailure.INSTALL, AppUpdateStep.INSTALL))
        updates.close()
        assertNull("nobody is locked out by an update that can't be installed", moment)
    }

    @Test
    fun `refusing the permission is not a way out`() = test {
        platform.allowed = false
        val updates = downloaded()
        settle()
        updates.openUpdate()
        updates.install()
        await(AppUpdatePhase.Failed(AppUpdateFailure.PERMISSION, AppUpdateStep.INSTALL))
        updates.close()
        assertEquals(AppUpdateMoment.UPDATE, moment)
    }

    @Test
    fun `what's new opens once after an update`() = test {
        coordinator()
        settle()
        assertNull("fresh install", waiting)

        platform.updated = true
        val updates = restart(code = 17, name = "1.6.1")
        assertEquals(AppUpdateMoment.WHATS_NEW, waiting)
        restart(code = 17, name = "1.6.1")
        assertEquals("it was never on screen", AppUpdateMoment.WHATS_NEW, waiting)
        updates.openWaiting()
        assertEquals(AppUpdateMoment.WHATS_NEW, moment)
        settings = AppSettings()
        val again = restart(code = 17, name = "1.6.1")
        assertNull("not even after a killed process or a settings reset", waiting)
        again.openWhatsNew()
        assertEquals("Settings opens it again", AppUpdateMoment.WHATS_NEW, moment)
        restart(code = 16)
        assertNull("downgrade", waiting)
        restart(code = 17, name = "1.6.1")
        assertNull(waiting)
        restart(code = 18, name = "1.6.2")
        assertEquals(AppUpdateMoment.WHATS_NEW, waiting)
    }

    @Test
    fun `what's new and a newer version take turns`() = test {
        platform.updated = true
        val updates = coordinator()
        awaitWaiting(AppUpdateMoment.WHATS_NEW)
        updates.onForeground()
        await(AppUpdatePhase.Available)
        settle()
        assertEquals(AppUpdateMoment.WHATS_NEW, waiting)
        updates.openWaiting()
        updates.close()
        updates.onForeground()
        settle()
        assertNull("one full screen per visit", waiting)
        updates.onBackground()
        updates.onForeground()
        awaitWaiting(AppUpdateMoment.UPDATE)
    }

    @Test
    fun `without bundled notes there is nothing to open`() = test {
        platform.updated = true
        platform.notes = null
        val updates = coordinator()
        settle()
        assertNull(waiting)
        updates.openWhatsNew()
        assertNull(moment)
    }

    @Test
    fun `a release that is taken back leaves the screen`() {
        val open = AppUpdateState().on(AppUpdateEvent.CheckDone(info, newer = true, atMs = 1)).copy(moment = AppUpdateMoment.UPDATE)
        assertEquals(AppUpdateMoment.UPDATE, open.on(AppUpdateEvent.CheckDone(info, newer = true, atMs = 2)).moment)
        assertNull(open.on(AppUpdateEvent.CheckDone(null, newer = false, atMs = 2)).moment)
        val reading = open.copy(moment = AppUpdateMoment.WHATS_NEW, waiting = AppUpdateMoment.UPDATE).on(AppUpdateEvent.CheckDone(null, newer = false, atMs = 2))
        assertEquals(AppUpdateMoment.WHATS_NEW, reading.moment)
        assertNull(reading.waiting)
    }

    @Test
    fun `a moment waits for a quiet screen`() {
        fun quiet(pushed: Boolean = false, detail: Boolean = false, sheet: Boolean = false, typing: Boolean = false, downloading: Boolean = false) =
            quietForMoment(screenPushed = pushed, detailOpen = detail, sheetOpen = sheet, typing = typing, downloading = downloading)
        assertTrue(quiet())
        assertFalse(quiet(pushed = true))
        assertFalse(quiet(detail = true))
        assertFalse(quiet(sheet = true))
        assertFalse(quiet(typing = true))
        assertFalse(quiet(downloading = true))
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
