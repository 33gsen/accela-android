package com.tachibanalabs.accela.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameUpdatesTest {

    private val mb = 1024L * 1024

    private fun game(
        build: String? = "100",
        depots: List<InstalledDepot> = listOf(InstalledDepot("11", "a", 100 * mb)),
        available: Set<String> = emptySet(),
        appId: String? = "10",
    ) = InstalledGame(path = "/g", name = "Game", appId = appId, buildId = build, depots = depots, availableDepotIds = available)

    private fun depot(id: String, gid: String, size: Long? = 100 * mb, os: String = "windows", dlc: String? = null) =
        SteamDepot(id, os = listOf(os), dlcAppId = dlc, manifest = SteamManifest(gid, size, size?.div(2)))

    private fun steam(build: String? = "200", vararg depots: SteamDepot) =
        CachedSteamApp(5L, SteamAppInfo("10", buildId = build, updatedAtSec = 9L, depots = depots.toList()))

    private fun state(game: InstalledGame, cached: CachedSteamApp?, checking: Boolean = false, failed: Boolean = false) =
        GameUpdatePolicy.version(game, cached, checking, failed).state

    private fun plan(game: InstalledGame, cached: CachedSteamApp) = (state(game, cached) as UpdateState.Available).plan

    private fun zip(build: String?, vararg depots: Pair<String, String>, appId: String = "10") =
        DepotList(appId = appId, buildId = build, depots = depots.map { (id, gid) -> Depot(id, manifestId = gid, sizeBytes = 7L) })

    // ---- comparison ----

    @Test
    fun buildsCompareAsNumbers() {
        assertTrue(GameUpdatePolicy.compareBuilds("9999999", "22529139")!! < 0)
        assertEquals(0, GameUpdatePolicy.compareBuilds(" 5", "5"))
        assertNull(GameUpdatePolicy.compareBuilds("abc", "5"))
        assertNull(GameUpdatePolicy.compareBuilds(null, "5"))
    }

    @Test
    fun changedManifestIsAnUpdate() {
        val p = plan(game(), steam("200", depot("11", "b")))
        assertEquals("100" to "200", p.fromBuild to p.toBuild)
        assertEquals(listOf(UpdateDepot("11", "b", "a", 100 * mb, 50 * mb)), p.depots)
        assertEquals(50 * mb, p.maxDownloadBytes)
    }

    @Test
    fun sameManifestIsCurrentEvenWhenTheBuildMoved() {
        assertEquals(UpdateState.UpToDate, state(game(), steam("200", depot("11", "a"))))
    }

    @Test
    fun neverOffersADowngrade() {
        assertEquals(UpdateState.UpToDate, state(game(build = "300"), steam("200", depot("11", "b"))))
    }

    @Test
    fun oldMetaWithoutManifestsFallsBackToTheBuild() {
        val old = listOf(InstalledDepot("11"))
        assertEquals(listOf("11"), plan(game(depots = old), steam("200", depot("11", "b"), depot("12", "c"))).depots.map { it.id })
        assertEquals(UpdateState.UpToDate, state(game(build = "200", depots = old), steam("200", depot("11", "b"))))
        assertEquals(UpdateState.Unknown(UpdateUnknown.NO_BUILD), state(game(build = null, depots = emptyList()), steam("200", depot("11", "b"))))
    }

    @Test
    fun everyUnknownHasAReason() {
        assertEquals(UpdateState.Unknown(UpdateUnknown.NO_APP_ID), state(game(appId = null), null))
        assertEquals(UpdateState.Unknown(UpdateUnknown.NOT_CHECKED), state(game(), null))
        assertEquals(UpdateState.Unknown(UpdateUnknown.NO_PUBLIC_INFO), state(game(), CachedSteamApp(1L, null)))
        assertEquals(UpdateState.Checking, state(game(), null, checking = true))
        assertEquals(UpdateState.Error, state(game(), null, failed = true))
        // An older answer is still an answer while (re)checking or offline.
        assertEquals(UpdateState.UpToDate, state(game(), steam("100", depot("11", "a")), checking = true, failed = true))
    }

    @Test
    fun newBaseDepotsJoinButSkippedOnesAreRespected() {
        val cached = steam("200", depot("11", "b"), depot("12", "c"), depot("13", "d", dlc = "77"), depot("14", "e", os = "macos"))
        // 12 did not exist when the game was installed.
        val added = plan(game(available = setOf("11")), cached)
        assertEquals(listOf("11" to false, "12" to true, "13" to true), added.depots.map { it.id to it.isNew })
        assertEquals(listOf("13"), added.newDlc.map { it.id })
        // 12 was offered and the user left it out.
        assertEquals(listOf("11", "13"), plan(game(available = setOf("11", "12")), cached).depots.map { it.id })
        // Unknown offer + nothing changed: a missing depot alone is not an update.
        assertEquals(UpdateState.UpToDate, state(game(), steam("200", depot("11", "a"), depot("12", "c"))))
    }

    @Test
    fun missingSizeIsUnknownNotZero() {
        assertNull(plan(game(), steam("200", depot("11", "b", size = null))).maxDownloadBytes)
    }

    @Test
    fun updatesComeFirstAndUnknownLast() {
        val rows = listOf("Zed" to steam("200", depot("11", "a")), "Mid" to null, "Abc" to steam("200", depot("11", "a")), "Upd" to steam("200", depot("11", "b")))
            .map { (name, cached) -> game().copy(name = name) to GameUpdatePolicy.version(game(), cached) }
        assertEquals(listOf("Upd", "Abc", "Zed", "Mid"), GameUpdatePolicy.sorted(rows).map { it.first.name })
    }

    @Test
    fun newDlcComesAloneTooButNeverToWhoLeftDlcOut() {
        val out = steam("200", depot("11", "a"), depot("13", "d", dlc = "77"), depot("14", "e", dlc = "78"))
        val had = listOf(InstalledDepot("11", "a"), InstalledDepot("13", "d"))
        assertEquals(listOf("14"), plan(game(depots = had, available = setOf("11", "13")), out).depots.map { it.id })
        assertEquals("13 was offered and left out", UpdateState.UpToDate, state(game(available = setOf("11", "13")), out))
        assertEquals("nobody knows what was offered", UpdateState.UpToDate, state(game(), out))
        assertEquals("already on this build", UpdateState.UpToDate, state(game(build = "200", available = setOf("11")), out))
    }

    @Test
    fun whoTookSomeDlcGetsTheNextOneButNotTheRefusedOne() {
        // 13 (DLC 77) was refused, 14 (DLC 78) was taken; 15 is another part of 77, 16 is new.
        val had = listOf(InstalledDepot("11", "a"), InstalledDepot("14", "e"))
        val out = steam("200", depot("11", "a"), depot("13", "d", dlc = "77"), depot("14", "e", dlc = "78"), depot("15", "f", dlc = "77"), depot("16", "g", dlc = "79"))
        assertEquals(listOf("16"), plan(game(depots = had, available = setOf("11", "13", "14")), out).depots.map { it.id })
    }

    // ---- Hubcap zip against Steam ----

    @Test
    fun newContentHubcapDoesNotHaveIsNotWaitedForForever() {
        val p = plan(game(available = setOf("11")), steam("200", depot("11", "a"), depot("13", "d", dlc = "77")))
        assertEquals(ZipCheck.WithoutNew("200"), UpdateZipVerifier.check(p, zip("200", "11" to "a")))
        assertEquals("an old zip may still get it", ZipCheck.Behind("150", "200"), UpdateZipVerifier.check(p, zip("150", "11" to "a")))
        assertEquals(ZipCheck.Behind(null, "200"), UpdateZipVerifier.check(p, zip(null, "11" to "a")))
        assertEquals(ZipCheck.Behind("200", "200"), UpdateZipVerifier.check(p, zip("200", "11" to "a", "13" to "old")))
        assertEquals(listOf("13"), (UpdateZipVerifier.check(p, zip("200", "11" to "a", "13" to "d")) as ZipCheck.Ready).depotIds)
        // With the game itself changed, what Hubcap has goes in without it.
        val both = plan(game(available = setOf("11")), steam("200", depot("11", "b"), depot("13", "d", dlc = "77")))
        assertEquals(listOf("11"), (UpdateZipVerifier.check(both, zip("200", "11" to "b")) as ZipCheck.Ready).depotIds)
    }

    @Test
    fun zipWithTheSameManifestsIsReadyWithOnlyTheChangedDepots() {
        val p = plan(game(depots = listOf(InstalledDepot("11", "a"), InstalledDepot("12", "c"))), steam("200", depot("11", "b"), depot("12", "c")))
        val check = UpdateZipVerifier.check(p, zip("200", "11" to "b", "12" to "c")) as ZipCheck.Ready
        assertEquals(listOf("11"), check.depotIds)
        assertEquals("200", check.toBuild)
        assertEquals(listOf("11", "12"), check.availableDepotIds)
        assertEquals(7L, check.sizeBytes)
    }

    @Test
    fun oldZipIsNeverInstalled() {
        val p = plan(game(), steam("200", depot("11", "b")))
        assertEquals(ZipCheck.Behind("150", "200"), UpdateZipVerifier.check(p, zip("150", "11" to "x")))
        assertEquals(ZipCheck.Behind("150", "200"), UpdateZipVerifier.check(p, zip("150", "11" to "a")))
        assertEquals(ZipCheck.Behind(null, "200"), UpdateZipVerifier.check(p, zip(null, "99" to "b")))
    }

    @Test
    fun zipNewerThanOurCachedAnswerIsAccepted() {
        val p = plan(game(), steam("200", depot("11", "b")))
        assertEquals("250", (UpdateZipVerifier.check(p, zip("250", "11" to "z")) as ZipCheck.Ready).toBuild)
    }

    @Test
    fun wrongOrEmptyZipIsInvalid() {
        val p = plan(game(), steam("200", depot("11", "b")))
        assertEquals(ZipCheck.Invalid, UpdateZipVerifier.check(p, zip("200")))
        assertEquals(ZipCheck.Invalid, UpdateZipVerifier.check(p, zip("200", "11" to "b", appId = "99")))
    }

    // ---- space ----

    @Test
    fun spaceCoversGrowthAndRebuildingTheLargestDepot() {
        val g = game()
        val p = plan(g, steam("200", depot("11", "b", size = 150 * mb)))
        assertEquals((50 + 150 + 256) * mb, UpdateSpace.needed(p, g))
        assertEquals(56 * mb, UpdateSpace.missing(p, g, 400 * mb))
        assertNull(UpdateSpace.missing(p, g, 500 * mb))
        assertNull(UpdateSpace.missing(p, g, null))
    }
}
