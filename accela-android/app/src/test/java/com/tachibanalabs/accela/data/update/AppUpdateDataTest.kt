package com.tachibanalabs.accela.data.update

import com.tachibanalabs.accela.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
    fun `automatic check runs every few hours and not after every failure`() {
        val wait = AppUpdatePolicy.CHECK_TTL_MS
        val now = 10 * wait
        fun due(online: Boolean = true, checked: Long = 0L, tried: Long? = null) =
            AppUpdatePolicy.shouldAutoCheck(online, checked, tried, now)
        assertTrue(due())
        assertFalse(due(online = false))
        assertFalse(due(checked = now - wait + 1))
        assertTrue(due(checked = now - wait))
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
    fun `an update ACCELA can install always opens, one from GitHub only once`() {
        val info = UpdateInfo(versionName = "1.6.1", tag = "v1.6.1")
        val ready = info.copy(versionCode = 17, apkUrl = "https://x/a.apk", sha256 = "a".repeat(64), size = 1_000)
        assertTrue(ready.installable && !info.installable)
        fun offer(asked: Boolean = false, dismissed: String? = null, newer: Boolean = true, latest: UpdateInfo? = info) =
            AppUpdatePolicy.shouldOffer(asked, latest, dismissed, newer)
        assertTrue(offer(latest = ready))
        assertTrue("closed before", offer(latest = ready, dismissed = "v1.6.1"))
        assertTrue(offer())
        assertFalse("closed once", offer(dismissed = "v1.6.1"))
        assertTrue("another release", offer(dismissed = "v1.6.0"))
        assertTrue("asked for it", offer(asked = true, dismissed = "v1.6.1"))
        assertFalse(offer(asked = true, newer = false, latest = ready))
        assertFalse(offer(asked = true, latest = null))
    }

    @Test
    fun `what's new opens after an update and never on a fresh install`() {
        fun launch(seen: Int?, updated: Boolean) = WhatsNewPolicy.onLaunch(seen, currentCode = 17, updatedBefore = updated)
        assertEquals("fresh install", WhatsNewPolicy.Launch.REMEMBER, launch(seen = null, updated = false))
        assertEquals("updated from a version without this record", WhatsNewPolicy.Launch.SHOW, launch(seen = null, updated = true))
        assertEquals(WhatsNewPolicy.Launch.SHOW, launch(seen = 16, updated = true))
        assertEquals("same version again", WhatsNewPolicy.Launch.NOTHING, launch(seen = 17, updated = true))
        assertEquals("downgrade", WhatsNewPolicy.Launch.NOTHING, launch(seen = 18, updated = true))
    }

    @Test
    fun `bundled notes follow the language and survive a missing file`() {
        val files = mapOf(BundledNotes.EN_ASSET to "New\n", BundledNotes.PT_ASSET to "Novo\n")
        val both = BundledNotes.read(files::get)!!
        assertEquals("New", both.text(portuguese = false))
        assertEquals("Novo", both.text(portuguese = true))
        assertEquals("New", BundledNotes.read((files - BundledNotes.PT_ASSET)::get)!!.text(portuguese = true))
        assertEquals("Novo", BundledNotes.read((files - BundledNotes.EN_ASSET)::get)!!.text(portuguese = false))
        assertNull(BundledNotes.read { null })
        assertNull(BundledNotes.read { "  \n" })
    }

    /** The same files the build bundles: this version can't be released without a readable summary. */
    @Test
    fun `this version has its notes in both languages`() {
        val files = listOf("en", "pt-BR").map { File("../../release/notes/${BuildConfig.VERSION_NAME}.$it.md") }
        files.forEach { file ->
            assertTrue("missing $file", file.isFile)
            val story = ReleaseNotes.story(ReleaseNotes.parse(file.readText()))
            assertTrue("no list of changes in $file", story.any { part -> part is NotePart.Items })
        }
        assertFalse("not translated", files[0].readText() == files[1].readText())
    }

    @Test
    fun `notes read as a story`() {
        val story = ReleaseNotes.story(
            ReleaseNotes.parse(
                """
                ACCELA 1.7.0 is out.

                **Highlights**

                - **In-app updates.** ACCELA checks [GitHub](https://github.com/x).
                - **Design**: calmer.
                - Small fixes

                ## Installing:
                - Android 8.0+
                """.trimIndent(),
            ),
        )
        assertEquals(
            listOf(NotePart.Paragraph::class, NotePart.Heading::class, NotePart.Items::class, NotePart.Heading::class, NotePart.Items::class),
            story.map { it::class },
        )
        assertEquals(listOf("Highlights", "Installing"), story.filterIsInstance<NotePart.Heading>().map { it.text })
        val changes = (story[2] as NotePart.Items).items
        assertEquals(listOf("In-app updates", "Design", null), changes.map { it.title })
        assertEquals("ACCELA checks GitHub.", changes[0].body.joinToString("") { it.text })
        assertEquals("https://github.com/x", changes[0].body.first { it.url != null }.url)
        assertEquals("calmer.", changes[1].body.single().text)
        assertEquals("Small fixes", changes[2].body.single().text)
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
