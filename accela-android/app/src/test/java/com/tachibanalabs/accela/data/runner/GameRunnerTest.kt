package com.tachibanalabs.accela.data.runner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    private val ids = object : RunnerGameIds {
        val saved = mutableMapOf<Pair<String, String>, String>()
        override fun of(runner: InstalledRunner, game: RunnerGame) = saved[runner.packageName to game.path]
        override fun save(runner: InstalledRunner, game: RunnerGame, id: String) {
            saved[runner.packageName to game.path] = id
        }
    }
    private fun runner(apps: FakeApps) = IntentRunner(RunnerDetector.detect(apps).single(), apps, starter, ids)

    @Test
    fun `DroidDeck gets the program of the downloaded game`() {
        val apps = FakeApps("com.tencent.ig" to droidDeckApp("PUBG"))
        val runner = IntentRunner(RunnerDetector.detect(apps).single(), apps, starter, ids) { "content://files/Hollow%20Knight.exe" }
        // The files are what counts: it works the same without an AppID.
        assertEquals(RunnerReadiness.IF_IN_LIBRARY, runner.readiness(custom))
        assertEquals(RunnerOpenResult.OPENED_GAME, runner.open(custom))
        assertEquals(
            listOf(
                RunnerIntent(
                    "android.intent.action.VIEW", "com.tencent.ig", "com.droiddeck.launcher.FrontEndActivity",
                    data = "content://files/Hollow%20Knight.exe",
                ),
            ),
            starter.sent,
        )
    }

    @Test
    fun `GameHub Lite and BannerHub are asked by their own ID, once the user brought it`() {
        val lite = runner(FakeApps("gamehub.lite" to liteApp()))
        val banner = runner(FakeApps("com.miHoYo.GenshinImpact" to bannerApp("com.miHoYo.GenshinImpact")))
        for (runner in listOf(lite, banner)) {
            assertEquals(RunnerReadiness.NEEDS_ADDING, runner.readiness(custom))
            assertEquals("never by AppID, which is the person's Steam copy", RunnerOpenResult.OPENED_APP, runner.open(steam))
        }
        assertEquals(emptyList<RunnerIntent>(), starter.sent)

        assertFalse(lite.learn(custom, "49908"))
        assertFalse(banner.learn(custom, LITE_ID))
        assertTrue(lite.learn(custom, LITE_ID))
        assertTrue(banner.learn(custom, " 49908\n"))
        for (runner in listOf(lite, banner)) {
            assertEquals(RunnerReadiness.READY, runner.readiness(custom))
            assertEquals(RunnerOpenResult.OPENED_GAME, runner.open(custom))
            assertEquals("another game has its own", RunnerReadiness.NEEDS_ADDING, runner.readiness(custom.copy(path = "/games/Other")))
        }
        assertEquals(
            listOf(
                RunnerIntent(
                    "gamehub.lite.LAUNCH_GAME", "gamehub.lite", "com.xj.landscape.launcher.ui.gamedetail.GameDetailActivity",
                    extras = mapOf("localGameId" to LITE_ID, "autoStartGame" to true),
                ),
                RunnerIntent(
                    "com.miHoYo.GenshinImpact.LAUNCH_GAME", "com.miHoYo.GenshinImpact", "com.xiaoji.egggame.DeepLinkActivity",
                    extras = mapOf("localGameId" to "49908", "autoStartGame" to true),
                ),
            ),
            starter.sent,
        )
    }

    @Test
    fun `an ID is told apart from anything else that was copied`() {
        assertEquals(LITE_ID, RunnerGameIds.parse(RunnerBuild.GAMEHUB_LITE, "Local Game ID: $LITE_ID"))
        for (build in listOf(RunnerBuild.GAMEHUB_LITE, RunnerBuild.BANNERHUB)) {
            listOf(null, "", "local_", "/storage/emulated/0/Games", "-1", "0", "gog_12", "99999999999").forEach { assertNull("$build $it", RunnerGameIds.parse(build, it)) }
        }
        assertNull("the store app has no such door", RunnerGameIds.parse(RunnerBuild.GAMEHUB, LITE_ID))
    }

    @Test
    fun `the store GameHub is only opened`() {
        val runner = runner(FakeApps("com.xiaoji.egggame" to stockGameHub()))
        assertEquals(RunnerReadiness.APP_ONLY, runner.readiness(steam))
        assertFalse(runner.learn(steam, LITE_ID))
        assertEquals(RunnerOpenResult.OPENED_APP, runner.open(steam))
        assertEquals(emptyList<RunnerIntent>(), starter.sent)
        assertEquals(listOf("com.xiaoji.egggame"), starter.opened)
    }

    @Test
    fun `a game without a program opens DroidDeck alone`() {
        val deck = runner(FakeApps("com.droiddeck.launcher" to droidDeckApp()))
        assertEquals(RunnerReadiness.APP_ONLY, deck.readiness(steam))
        assertEquals(RunnerOpenResult.OPENED_APP, deck.open(steam))
        assertEquals(emptyList<RunnerIntent>(), starter.sent)
    }

    @Test
    fun `a refused intent falls back to the app, and says when that fails too`() {
        starter.accepts = { false }
        val runner = runner(FakeApps("banner.hub" to bannerApp("banner.hub")))
        runner.learn(steam, "7")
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

    // ---- The game's program ----------------------------------------------------------------------

    @Test
    fun `the biggest program that is not an installer is the game`() {
        val path = folder(
            "Launcher.exe" to "x", "unins000.exe" to "xxxxxxxxxx", "Engine/Binaries/CrashReportClient.exe" to "xxxxxxxxxx",
            "_CommonRedist/vcredist/big.exe" to "xxxxxxxxxx", "Game/Binaries/Win64/Game-Win64-Shipping.EXE" to "xxxxx", "data.pak" to "xxxxxxxxxxxx",
        )
        assertEquals("Game-Win64-Shipping.EXE", GamePrograms.find(path)?.name)
        assertNull(GamePrograms.find("/nowhere"))
        assertNull(GamePrograms.find(""))
    }

    @Test
    fun `a program is named only when there is no choice to make`() {
        val one = folder("Bin/Game.exe" to "x", "UnityCrashHandler64.exe" to "xxxx", "_CommonRedist/vcredist_x64.exe" to "x")
        assertEquals("Bin/Game.exe", GamePrograms.only(one))
        File(one, "Launcher.exe").writeText("x")
        assertNull(GamePrograms.only(one))
        assertNull(GamePrograms.only("/nowhere"))
    }

    @Test
    fun `a program is named the way Android's files are`() {
        assertEquals(
            "content://com.android.externalstorage.documents/document/1A2B-3C4D%3AGames%2FTwo%20Words%2Fa%2Bb.exe",
            GamePrograms.documentLink(File("/storage/1A2B-3C4D/Games/Two Words/a+b.exe")),
        )
        assertNull(GamePrograms.documentLink(File("/nowhere/a.exe")))
    }

    private companion object {
        const val LITE_ID = "local_98a0fa35-f83b-4f1a-ba32-4d9c0381c713"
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
