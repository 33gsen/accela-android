package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.ui.state.AppSettings
import com.tachibanalabs.accela.ui.state.JobPort
import com.tachibanalabs.accela.ui.state.JobUpdate
import com.tachibanalabs.accela.ui.state.QueueJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The engine arguments the app uses for downloads and updates. */
class EngineArgsTest {
    private val job = QueueJob(id = "1", fileName = "Game.zip", displayName = "Game")

    @Test
    fun `compatibility is always requested`() {
        for (settings in listOf(AppSettings(runSteamless = true), AppSettings(runSteamless = false))) {
            val args = downloadPostProcessArgs(settings, job)
            assertEquals("compatibility comes after preparation", "--apply-goldberg", args.last())
            assertFalse("the engine can never be asked to skip it", "--no-goldberg" in args)
        }
    }

    @Test
    fun `preparation still follows the setting and an update keeps it`() {
        assertEquals(
            listOf("--steamless", "--apply-goldberg"),
            downloadPostProcessArgs(AppSettings(runSteamless = true), job),
        )
        assertEquals(
            listOf("--no-steamless", "--apply-goldberg"),
            downloadPostProcessArgs(AppSettings(runSteamless = false), job),
        )
        val updating = job.copy(update = JobUpdate("1", "2", keepSteamless = true))
        assertEquals(
            listOf("--steamless", "--apply-goldberg"),
            downloadPostProcessArgs(AppSettings(runSteamless = false), updating),
        )
    }

    @Test
    fun `an Android version gets the files as they are published`() {
        val settings = AppSettings(runSteamless = true)
        for (system in listOf(GameSystem.LINUX, GameSystem.MAC)) {
            assertEquals(listOf("--no-steamless", "--no-goldberg"), downloadPostProcessArgs(settings, job.copy(system = system, port = JobPort("a/b", "B", clean = true))))
        }
        assertEquals("--no-steamless", downloadPostProcessArgs(settings, job.copy(port = JobPort("a/b", "B"))).first())
        assertEquals("--steamless", downloadPostProcessArgs(AppSettings(runSteamless = false), job.copy(port = JobPort("a/b", "B", clean = true))).first())
    }
}
