package com.tachibanalabs.accela.data.ports

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PortReleasesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun asset(name: String, downloads: Int = 0, size: Int = 9) =
        """{"name":"$name","size":$size,"download_count":$downloads,"browser_download_url":"https://x/$name"}"""

    private fun release(tag: String, date: String, vararg assets: String, extra: String = "") =
        """{"tag_name":"$tag","published_at":"${date}T10:00:00Z",$extra"assets":[${assets.joinToString()}]}"""

    private fun newest(vararg releases: String, pick: String? = null) = PortReleaseCodec.newest("[${releases.joinToString()}]", pick)

    private fun version(repo: String = "a/b", date: String = "2026-12-01") =
        PortVersion(repo, "b", "a", PortNeed.NOTHING, packageName = "com.b", signer = "s", date = date, apk = PortApk("https://x/listed.apk", 5L))

    private fun catalog(v: PortVersion) = PortCatalog("2026-12-31", mapOf("10" to PortGame("10", "Game", listOf(v))))

    @Test
    fun `the newest finished release wins, whatever the order`() {
        val found = newest(
            release("v1", "2026-01-01", asset("one.apk")),
            release("v3", "2026-03-01", asset("three.apk"), extra = """"prerelease":true,"""),
            release("v2", "2026-02-01", asset("two.apk")),
            release("v4", "2026-04-01", asset("notes.zip")),
            release("v5", "2026-05-01", asset("five.apk"), extra = """"draft":true,"""),
        )!!
        assertEquals("v2" to "2026-02-01", found.version to found.date)
        assertEquals("a test one when it is all there is", "v3", newest(release("v3", "2026-03-01", asset("t.apk"), extra = """"prerelease":true,"""))!!.version)
    }

    @Test
    fun `the app is the one for this kind of device`() {
        fun url(vararg names: String, pick: String? = null) = newest(release("v", "2026-01-01", *names.map { asset(it) }.toTypedArray()), pick = pick)?.url
        assertEquals("https://x/game-arm64-v8a.apk", url("game-universal.apk", "game-x86_64.apk", "game-arm64-v8a.apk"))
        assertEquals("https://x/game.apk", url("game-debug.apk", "game.apk"))
        assertEquals("https://x/game-debug.apk", url("game-debug.apk"))
        assertEquals("https://x/other.apk", url("game-arm64.apk", "other.apk", pick = "^other"))
        assertNull("nothing for arm64", url("game-x86.apk", "game-armeabi-v7a.apk"))
        assertNull(PortReleaseCodec.newest("""{"message":"rate limit"}"""))
        assertNull(PortReleaseCodec.newest("<html>"))
    }

    @Test
    fun `a project is asked once in a while, and again when it didn't answer`() = runBlocking {
        var now = 1_000_000_000_000L
        var asked = 0
        var answer: () -> String? = { throw IOException() }
        val releases = PortReleases(PortStore.of(tmp.root), ask = { asked++; answer() }, clock = { now }, io = Dispatchers.Unconfined)
        assertFalse(releases.look(listOf(version())))
        answer = { "[${release("v2", "2026-12-20", asset("two.apk"))}]" }
        assertTrue(releases.look(listOf(version(), version())))
        assertEquals("the failure, then once for both", 2, asked)
        assertFalse(releases.look(listOf(version())))
        assertEquals(2, asked)
        now += PortReleases.TTL_MS
        assertFalse("nothing new there", releases.look(listOf(version())))
        assertEquals(3, asked)
        assertEquals("v2", PortStore.of(tmp.root).releases().getValue("a/b com.b").version)
    }

    @Test
    fun `two games of one project get their own app from one answer`() = runBlocking {
        var asked = 0
        val body = "[${release("v2", "2026-12-20", asset("Sam-First.apk"), asset("Sam-Second.apk"))}]"
        val releases = PortReleases(PortStore.of(tmp.root), ask = { asked++; body }, io = Dispatchers.Unconfined)
        val first = version().copy(packageName = "com.first", pick = "First")
        val second = version().copy(packageName = "com.second", pick = "Second")
        assertTrue(releases.look(listOf(first, second)))
        assertEquals(1, asked)
        val known = PortStore.of(tmp.root).releases()
        assertEquals("https://x/Sam-First.apk", PortReleases.apply(catalog(first), known).games.getValue("10").versions.single().apk.url)
        assertEquals("https://x/Sam-Second.apk", PortReleases.apply(catalog(second), known).games.getValue("10").versions.single().apk.url)
    }

    @Test
    fun `the list is only replaced by something as new as itself`() {
        val known = mapOf("a/b com.b" to PortRelease("v2", "2026-12-20", "https://x/two.apk", 9L))
        fun after(date: String) = PortReleases.apply(catalog(version(date = date)), known).games.getValue("10").versions.single()
        assertEquals("https://x/two.apk", after("2026-12-01").apk.url)
        assertEquals("v2", after("2026-12-20").version)
        assertEquals("the list has a newer one", "https://x/listed.apk", after("2026-12-25").apk.url)
    }
}
