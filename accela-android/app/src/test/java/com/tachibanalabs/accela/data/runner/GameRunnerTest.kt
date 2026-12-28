package com.tachibanalabs.accela.data.runner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What is sent to each runner, and when nothing is. */
class GameRunnerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val steam = RunnerGame("Hollow Knight", "/games/Hollow Knight", steamAppId = 367520)
    private val custom = steam.copy(steamAppId = null)

    private class Starter(var accepts: (RunnerIntent) -> Boolean = { true }, var appOpens: Boolean = true) : RunnerStarter {
        val sent = mutableListOf<RunnerIntent>()
        val opened = mutableListOf<String>()
        override fun start(intent: RunnerIntent): Boolean {
            sent += intent
            return accepts(intent)
        }
        override fun openApp(packageName: String): Boolean {
            opened += packageName
            return appOpens
        }
    }

    private val starter = Starter()
    private fun runner(apps: FakeApps) = IntentRunner(RunnerDetector.detect(apps).single(), apps, starter)

    @Test
    fun `DroidDeck gets the documented link, then the documented action`() {
        starter.accepts = { it.action != RunnerIntents.ACTION_VIEW }
        val runner = runner(FakeApps("com.tencent.ig" to droidDeckApp("PUBG")))
        assertEquals(RunnerReadiness.IF_IN_LIBRARY, runner.readiness(steam))
        assertEquals(RunnerOpenResult.OPENED_GAME, runner.open(steam))
        assertEquals(
            listOf(
                RunnerIntent("android.intent.action.VIEW", "com.tencent.ig", data = "droiddeck://game/367520"),
                RunnerIntent(
                    "com.droiddeck.launcher.LAUNCH_GAME", "com.tencent.ig", "com.droiddeck.launcher.FrontEndActivity",
                    extras = mapOf("app_id" to "367520", "game_source" to "STEAM"),
                ),
            ),
            starter.sent,
        )
    }

    @Test
    fun `GameHub Lite and BannerHub get explicit components`() {
        val extras = mapOf("steamAppId" to "367520", "autoStartGame" to true)
        runner(FakeApps("gamehub.lite" to liteApp())).open(steam)
        runner(FakeApps("com.miHoYo.GenshinImpact" to bannerApp("com.miHoYo.GenshinImpact"))).open(steam)
        assertEquals(
            listOf(
                RunnerIntent("gamehub.lite.LAUNCH_GAME", "gamehub.lite", "com.xj.landscape.launcher.ui.gamedetail.GameDetailActivity", extras = extras),
                RunnerIntent("com.miHoYo.GenshinImpact.LAUNCH_GAME", "com.miHoYo.GenshinImpact", "com.xiaoji.egggame.DeepLinkActivity", extras = extras),
            ),
            starter.sent,
        )
    }

    @Test
    fun `the store GameHub is only opened`() {
        val runner = runner(FakeApps("com.xiaoji.egggame" to stockGameHub()))
        assertEquals(RunnerReadiness.APP_ONLY, runner.readiness(steam))
        assertEquals(RunnerOpenResult.OPENED_APP, runner.open(steam))
        assertEquals(emptyList<RunnerIntent>(), starter.sent)
        assertEquals(listOf("com.xiaoji.egggame"), starter.opened)
    }

    @Test
    fun `a game without an AppID opens the app`() {
        for (apps in listOf(FakeApps("com.droiddeck.launcher" to droidDeckApp()), FakeApps("gamehub.lite" to liteApp()))) {
            assertEquals(RunnerReadiness.APP_ONLY, runner(apps).readiness(custom))
            assertEquals(RunnerOpenResult.OPENED_APP, runner(apps).open(custom))
        }
        assertEquals(emptyList<RunnerIntent>(), starter.sent)
    }

    @Test
    fun `a refused intent falls back to the app, and says when that fails too`() {
        starter.accepts = { false }
        val runner = runner(FakeApps("banner.hub" to bannerApp("banner.hub")))
        assertEquals(RunnerOpenResult.OPENED_APP, runner.open(steam))
        starter.appOpens = false
        assertEquals(RunnerOpenResult.FAILED, runner.open(steam))
    }

    @Test
    fun `nothing is sent once the package belongs to another app`() {
        val apps = FakeApps("com.tencent.ig" to droidDeckApp())
        val runner = runner(apps)
        apps.installed["com.tencent.ig"] = FakeApp("PUBG MOBILE")
        assertEquals(RunnerOpenResult.FAILED, runner.open(steam))
        assertFalse(runner.openApp())
        apps.installed["com.tencent.ig"] = bannerApp("com.tencent.ig")
        assertEquals("another runner is another contract", RunnerOpenResult.FAILED, runner.open(steam))
        assertEquals(emptyList<Any>(), starter.sent + starter.opened)
    }

    // ---- Steam AppID ----------------------------------------------------------------------------

    private fun folder(vararg files: Pair<String, String>): String {
        val dir = tmp.newFolder("Game")
        files.forEach { (name, text) -> File(dir, name).apply { parentFile?.mkdirs() }.writeText(text) }
        return dir.path
    }

    @Test
    fun `the folder's own data names the game`() {
        val path = folder(".accela/meta.json" to """{"appid":"367520","name":"Hollow Knight"}""", "steam_appid.txt" to "10")
        assertEquals(367520, SteamAppIds.of(path, known = "99"))
    }

    @Test
    fun `a custom game's number is not an AppID`() {
        val path = folder("Game.pcgame" to "601437197", ".gamenative" to """{"appId":601437197}""")
        assertNull("even when the Library shows it", SteamAppIds.of(path, known = "601437197"))
    }

    @Test
    fun `the steam_appid file counts, except for the sample app`() {
        val path = folder("steam_appid.txt" to "367520\n")
        assertEquals(367520, SteamAppIds.of(path, null))
        File(path, "steam_appid.txt").writeText("480")
        assertNull(SteamAppIds.of(path, null))
    }

    @Test
    fun `what the job knew is used when the folder cannot be read`() {
        assertEquals(367520, SteamAppIds.of("/nowhere", " 367520 "))
        listOf(null, "", "0", "-5", "abc", "99999999999").forEach { assertNull("$it", SteamAppIds.of("", it)) }
    }
}
