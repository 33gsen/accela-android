package com.tachibanalabs.accela.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal const val SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
internal const val APK_URL = "https://github.com/33gsen/accela-android/releases/download/v1.6.1/Accela.apk"

internal fun latestJson(
    schema: String = "1",
    name: String = "1.6.1",
    code: String = "17",
    url: String = APK_URL,
    sha: String = SHA,
) = """{"schemaVersion":$schema,"versionName":"$name","versionCode":$code,"tag":"v1.6.1","apk":"Accela.apk","apkUrl":"$url",
    "sha256":"$sha","size":115000000,"publishedAt":"2026-12-28T00:00:00Z","notesEn":"New","notesPt":"Novo","future":true}"""

internal fun githubRelease(digest: String? = "sha256:$SHA", prerelease: Boolean = false, tag: String = "v1.6.1") =
    """{"tag_name":"$tag","draft":false,"prerelease":$prerelease,"published_at":"2026-12-28T00:00:00Z","body":"## Notes",
    "assets":[{"name":"latest.json","browser_download_url":"x"},
    {"name":"Accela.apk","size":115000000,"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$APK_URL"},
    {"name":"SHA256SUMS","browser_download_url":"https://github.com/33gsen/accela-android/releases/download/v1.6.1/SHA256SUMS"}]}"""

/** The release contract, versions, policy and the checks an APK must pass. */
class AppUpdateDataTest {

    @Test
    fun `latest json is read as published`() {
        val info = AppUpdateCodec.latestJson(latestJson(sha = SHA.uppercase()))!!
        assertEquals("1.6.1", info.versionName)
        assertEquals(17, info.versionCode)
        assertEquals("v1.6.1", info.tag)
        assertEquals(APK_URL, info.apkUrl)
        assertEquals(SHA, info.sha256)
        assertEquals(115_000_000L, info.size)
        assertTrue(info.installable)
    }

    @Test
    fun `a latest json that breaks the contract is refused`() {
        listOf(
            "", "[]", "<html>", latestJson(schema = "2"), latestJson(name = "soon"), latestJson(code = "0"), latestJson(sha = "abc"),
            latestJson(url = "http://github.com/33gsen/accela-android/releases/download/v1.6.1/Accela.apk"),
            latestJson(url = "https://github.com/someone/else/releases/download/v1/Accela.apk"),
            latestJson(url = "https://github.com/33gsen/accela-android/releases/download/../../../x/Accela.apk"),
        ).forEach { assertNull(it, AppUpdateCodec.latestJson(it)) }
    }

    @Test
    fun `the github api answers without a version code`() {
        val (info, sums) = AppUpdateCodec.githubRelease(githubRelease())!!
        assertEquals("1.6.1", info.versionName)
        assertNull(info.versionCode)
        assertEquals(SHA, info.sha256)
        assertEquals("## Notes", info.notes(portuguese = true))
        assertNotNull(sums)
        assertNull(AppUpdateCodec.githubRelease(githubRelease(digest = null))!!.first.sha256)
        assertNull("only stable releases", AppUpdateCodec.githubRelease(githubRelease(prerelease = true)))
        assertNull(AppUpdateCodec.githubRelease(githubRelease(tag = "nightly")))
    }

    @Test
    fun `sha256sums finds the apk line`() {
        assertEquals(SHA, AppUpdateCodec.sha256Sums("${"f".repeat(64)}  Accela-debug.apk\n$SHA  Accela.apk\n"))
        assertEquals(SHA, AppUpdateCodec.sha256Sums("$SHA *Accela.apk"))
        assertNull(AppUpdateCodec.sha256Sums("$SHA  Other.apk"))
        assertNull(AppUpdateCodec.sha256Sums("nothex  Accela.apk"))
    }

    @Test
    fun `version code decides and the name is only a fallback`() {
        val info = UpdateInfo(versionName = "1.6.1", tag = "v1.6.1", versionCode = 17)
        assertTrue(info.isNewerThan(16, "1.6.0"))
        assertFalse(info.isNewerThan(17, "1.6.0"))
        assertFalse("a higher name does not beat the code", info.copy(versionName = "9.0.0").isNewerThan(18, "1.7.0"))
        val byName = info.copy(versionCode = null)
        assertTrue(byName.isNewerThan(16, "1.6.0"))
        assertFalse(byName.isNewerThan(16, "1.6.1"))
        assertFalse(byName.isNewerThan(16, "unknown"))
    }

    @Test
    fun `automatic check runs once a day and not after every failure`() {
        val day = AppUpdatePolicy.CHECK_TTL_MS
        val now = 10 * day
        fun due(enabled: Boolean = true, online: Boolean = true, checked: Long = 0L, tried: Long? = null) =
            AppUpdatePolicy.shouldAutoCheck(enabled, online, checked, tried, now)
        assertTrue(due())
        assertFalse(due(enabled = false))
        assertFalse(due(online = false))
        assertFalse(due(checked = now - day + 1))
        assertTrue(due(checked = now - day))
        assertTrue("clock moved back", due(checked = now + 5))
        assertFalse(due(tried = now - 60_000))
        assertTrue(due(tried = now - AppUpdatePolicy.RETRY_MS))
    }

    @Test
    fun `one notification per version`() {
        val info = UpdateInfo(versionName = "1.6.1", tag = "v1.6.1")
        fun notify(enabled: Boolean = true, permitted: Boolean = true, notified: String? = null, newer: Boolean = true) =
            AppUpdatePolicy.shouldNotify(enabled, permitted, info, notified, newer)
        assertTrue(notify())
        assertTrue(notify(notified = "v1.6.0"))
        assertFalse(notify(notified = "v1.6.1"))
        assertFalse(notify(enabled = false))
        assertFalse(notify(permitted = false))
        assertFalse(notify(newer = false))
    }

    @Test
    fun `notes follow the language and fall back to the other one`() {
        val info = UpdateInfo("1.6.1", "v1.6.1", notesEn = "New", notesPt = "Novo")
        assertEquals("New", info.notes(portuguese = false))
        assertEquals("Novo", info.notes(portuguese = true))
        assertEquals("New", info.copy(notesPt = " ").notes(portuguese = true))
        assertEquals("Novo", info.copy(notesEn = "").notes(portuguese = false))
    }

    @Test
    fun `notes keep simple markdown and drop the rest`() {
        val blocks = ReleaseNotes.parse(
            """
            ## What's new ##
            <!-- hidden -->
            - **Updates** inside the app
            * see [the guide](https://example.org/a) or [this](javascript:alert(1))
            1. `adb` not needed
            A line
            that continues

            ![shot](https://example.org/x.png)
            ---
            """.trimIndent(),
        )
        assertEquals(
            listOf(NoteBlock.Kind.HEADING, NoteBlock.Kind.BULLET, NoteBlock.Kind.BULLET, NoteBlock.Kind.BULLET, NoteBlock.Kind.PARAGRAPH),
            blocks.map { it.kind },
        )
        assertEquals("What's new", blocks[0].text)
        assertTrue(blocks[1].spans.first().bold)
        assertEquals("https://example.org/a", blocks[2].spans.first { it.text == "the guide" }.url)
        assertNull("only https links", blocks[2].spans.first { it.text == "this" }.url)
        assertTrue(blocks[3].spans.first().code)
        assertEquals("A line that continues", blocks[4].text)
    }

    @Test
    fun `an apk must match the published hash and this app's signature`() {
        val installed = ApkIdentity("com.tachibanalabs.accela", 16, setOf("aa"))
        val good = installed.copy(versionCode = 17)
        assertNull(ApkCheck.problem(SHA, SHA.uppercase(), installed, good))
        assertEquals(AppUpdateFailure.HASH, ApkCheck.problem(SHA, "0".repeat(64), installed, good))
        assertEquals("never without a hash", AppUpdateFailure.HASH, ApkCheck.problem(null, SHA, installed, good))
        assertEquals(AppUpdateFailure.SIGNATURE, ApkCheck.problem(SHA, SHA, installed, good.copy(signers = setOf("bb"))))
        assertEquals(AppUpdateFailure.SIGNATURE, ApkCheck.problem(SHA, SHA, installed, good.copy(signers = setOf("aa", "bb"))))
        assertEquals(AppUpdateFailure.SIGNATURE, ApkCheck.problem(SHA, SHA, installed, good.copy(packageName = "other")))
        assertEquals("not an apk", AppUpdateFailure.SIGNATURE, ApkCheck.problem(SHA, SHA, installed, null))
        assertEquals(AppUpdateFailure.INSTALL, ApkCheck.problem(SHA, SHA, installed, good.copy(versionCode = 16)))
        assertFalse("unknown is not a match", ApkCheck.sameSigners(emptySet(), emptySet()))
    }

    @Test
    fun `links point to the repository`() {
        assertEquals("https://github.com/33gsen/accela-android/releases/tag/v1.6.1", AppUpdateConfig.releaseUrl("v1.6.1"))
        assertEquals(AppUpdateConfig.RELEASES_URL, AppUpdateConfig.releaseUrl("../../x"))
        assertEquals("obtainium://add/https://github.com/33gsen/accela-android", AppUpdateConfig.OBTAINIUM_URL)
        assertEquals(
            "https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/33gsen/accela-android",
            AppUpdateConfig.OBTAINIUM_FALLBACK_URL,
        )
    }
}
