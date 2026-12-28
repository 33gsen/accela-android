package com.tachibanalabs.accela.data.runner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Which apps count as runners, and what each install may be asked. */
class RunnerDetectorTest {
    private fun one(packageName: String, app: FakeApp) = RunnerDetector.detect(FakeApps(packageName to app)).singleOrNull()

    /** Names a runner borrows, with the app that really owns them. */
    private val realApps = mapOf(
        "com.tencent.ig" to "PUBG MOBILE",
        "com.antutu.ABenchMark" to "AnTuTu Benchmark",
        "com.antutu.benchmark.full" to "AnTuTu 3DBench",
        "com.ludashi.benchmark" to "Master Lu",
        "com.ludashi.aibench" to "AiMark",
        "com.tencent.tmgp.cf" to "CrossFire",
        "com.miHoYo.GenshinImpact" to "Genshin Impact",
    )

    @Test
    fun `the real owners of borrowed names are never runners`() {
        val apps = FakeApps(*realApps.map { (pkg, label) -> pkg to FakeApp(label, open = setOf("$pkg.MainActivity")) }.toTypedArray())
        assertEquals(emptyList<InstalledRunner>(), RunnerDetector.detect(apps))
    }

    @Test
    fun `DroidDeck is found under every name by its own activity`() {
        for (pkg in listOf("com.droiddeck.launcher", "com.tencent.ig", "com.antutu.benchmark.full", "com.ludashi.benchmark")) {
            val runner = one(pkg, droidDeckApp(label = realApps[pkg] ?: "DroidDeck"))!!
            assertEquals(pkg, RunnerBuild.DROIDDECK, runner.build)
            assertEquals(listOf(RunnerEntry.DROIDDECK_VIEW, RunnerEntry.DROIDDECK_FRONT_END), runner.entries)
            assertEquals("DroidDeck", runner.name)
        }
    }

    @Test
    fun `DroidDeck is only asked in the ways this install supports`() {
        // 0.3.1: links, no FrontEndActivity. Before that: neither.
        assertEquals(listOf(RunnerEntry.DROIDDECK_VIEW), one("com.droiddeck.launcher", FakeApp("DroidDeck", links = setOf("droiddeck://game/")))!!.entries)
        assertEquals(listOf(RunnerEntry.DROIDDECK_FRONT_END), one("com.droiddeck.launcher", FakeApp("DroidDeck", open = setOf(DECK)))!!.entries)
        assertFalse(one("com.droiddeck.launcher", FakeApp("DroidDeck"))!!.opensGames)
        assertFalse("private to the app", one("com.droiddeck.launcher", FakeApp("DroidDeck", closed = setOf(DECK)))!!.opensGames)
        assertNull("the package name alone is not enough", one("com.droiddeck.launcher", FakeApp("Launcher")))
    }

    @Test
    fun `the store GameHub is found but not asked for games`() {
        val runner = one("com.xiaoji.egggame", stockGameHub())!!
        assertEquals(RunnerBuild.GAMEHUB, runner.build)
        assertFalse(runner.opensGames)
        assertEquals("a localised name changes nothing", runner.copy(label = "盖世游戏"), one("com.xiaoji.egggame", stockGameHub("盖世游戏")))
    }

    @Test
    fun `BannerHub published as GameHub is told apart by its launch action`() {
        val runner = one("com.xiaoji.egggame", bannerApp("com.xiaoji.egggame", label = "GameHub"))!!
        assertEquals(RunnerBuild.BANNERHUB, runner.build)
        assertEquals(listOf(RunnerEntry.BANNERHUB_DEEP_LINK), runner.entries)
        assertEquals(RunnerBuild.BANNERHUB, one("com.xiaoji.egggame", stockGameHub("BannerHub"))!!.build)
    }

    @Test
    fun `gamehub lite and BannerHub share a package and an action, not an activity`() {
        assertEquals(listOf(RunnerEntry.GAMEHUB_LITE_DETAIL), one("gamehub.lite", liteApp())!!.entries)
        val banner = one("gamehub.lite", bannerApp("gamehub.lite", label = "GameHub Lite"))!!
        assertEquals(RunnerBuild.BANNERHUB, banner.build)
        assertEquals(listOf(RunnerEntry.BANNERHUB_DEEP_LINK), banner.entries)
        // The action is only in the documentation, not in the manifest: the activity still tells.
        assertEquals(RunnerBuild.GAMEHUB_LITE, one("gamehub.lite", FakeApp("GameHub", open = setOf(DETAIL, LINK)))!!.build)
        assertEquals(RunnerBuild.BANNERHUB, one("gamehub.lite", FakeApp("GameHub", open = setOf(LINK)))!!.build)
    }

    @Test
    fun `every BannerHub variant is found by its activity, whatever it is called`() {
        val variants = listOf(
            "banner.hub", "com.tencent.ig", "com.antutu.ABenchMark", "com.antutu.benchmark.full",
            "com.tencent.tmgp.cf", "com.ludashi.aibench", "com.miHoYo.GenshinImpact",
        )
        for (pkg in variants) {
            for (app in listOf(bannerApp(pkg, realApps[pkg] ?: "BannerHub"), FakeApp("PUBG", open = setOf(LINK)))) {
                val runner = one(pkg, app)!!
                assertEquals(pkg, RunnerBuild.BANNERHUB, runner.build)
                assertEquals(pkg, listOf(RunnerEntry.BANNERHUB_DEEP_LINK), runner.entries)
            }
        }
    }

    @Test
    fun `GameHub Lite under a borrowed name is only asked if it declares the action`() {
        assertEquals(listOf(RunnerEntry.GAMEHUB_LITE_DETAIL), one("com.ludashi.benchmark", liteApp())!!.entries)
        val quiet = one("com.antutu.benchmark.full", FakeApp("GameHub Lite", open = setOf(DETAIL, LINK)))!!
        assertEquals(RunnerBuild.GAMEHUB_LITE, quiet.build)
        assertFalse(quiet.opensGames)
        // Known by name alone: the app can be opened, nothing else.
        assertFalse(one("com.antutu.ABenchMark", FakeApp("GameHub Lite"))!!.opensGames)
    }

    @Test
    fun `evidence for two runners is evidence for none`() {
        assertNull(one("com.antutu.benchmark.full", FakeApp("AnTuTu", open = setOf(DECK, LINK))))
        assertNull(one("com.antutu.benchmark.full", FakeApp("GameHub for DroidDeck")))
        assertEquals("an activity outweighs a name", RunnerBuild.DROIDDECK, one("com.tencent.ig", droidDeckApp("GameHub"))!!.build)
    }

    @Test
    fun `several runners are listed, and twins carry the name on the home screen`() {
        val found = RunnerDetector.detect(
            FakeApps(
                "com.droiddeck.launcher" to droidDeckApp(),
                "app.gamenative" to FakeApp("GameNative"),
                "banner.hub" to bannerApp("banner.hub"),
                "com.tencent.ig" to bannerApp("com.tencent.ig", "PUBG MOBILE"),
                "com.xiaoji.egggame" to stockGameHub(),
            ),
        )
        assertEquals(listOf("GameNative", "GameHub", "BannerHub", "BannerHub (PUBG MOBILE)", "DroidDeck"), found.map { it.name })
        assertEquals(found.size, found.map { it.packageName }.distinct().size)
    }

    @Test
    fun `the manifest names every package that is looked for, and asks for no more`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val queried = Regex("""<package android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals((RunnerDetector.packages + com.tachibanalabs.accela.data.community.RunnerCatalog.others.map { it.packageName }).toSet(), queried)
        assertFalse("QUERY_ALL_PACKAGES" in manifest)
    }

    @Test
    fun `only GameNative takes a configuration`() {
        assertEquals(listOf(RunnerKind.GAMENATIVE), RunnerKind.entries.filter { it.canApplyConfig })
        assertTrue(one("app.gamenative", FakeApp("GameNative"))!!.opensGames)
    }
}
