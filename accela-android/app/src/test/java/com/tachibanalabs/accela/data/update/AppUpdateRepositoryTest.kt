package com.tachibanalabs.accela.data.update

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** GitHub (a local server here), the saved answer and the download. */
class AppUpdateRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pages = HashMap<String, Pair<Int, ByteArray>>()
    private val threads = Executors.newCachedThreadPool()
    private var slow = false
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { exchange ->
            val (code, body) = pages[exchange.requestURI.path] ?: (404 to ByteArray(0))
            runCatching {
                exchange.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
                exchange.responseBody.use { out ->
                    if (slow) {
                        out.write(body, 0, body.size / 2)
                        out.flush()
                        Thread.sleep(3_000)
                    } else {
                        out.write(body)
                    }
                }
            }
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val http = UpdateHttp("test")
    private val github = GitHubReleases(http, "$base/latest.json", "$base/api", { "$base/sums" })
    private val record get() = File(tmp.root, "app_update.json")
    private val apks get() = File(tmp.root, "apk")
    private var free = Long.MAX_VALUE

    private fun repository(source: ReleaseSource = github) =
        AppUpdateRepository(source, record, apks, http, scope, freeBytes = { free }, clock = { 5_000L }, io = Dispatchers.Default)

    private fun page(path: String, body: String, code: Int = 200) {
        pages[path] = code to body.toByteArray()
    }

    private fun apk(bytes: ByteArray, sha: String = sha(bytes)): UpdateInfo {
        pages["/Accela.apk"] = 200 to bytes
        return UpdateInfo("1.6.1", "v1.6.1", 17, "$base/Accela.apk", sha, bytes.size.toLong())
    }

    private fun sha(bytes: ByteArray) = ApkCheck.fingerprint(bytes)

    private fun failure(block: suspend () -> Unit): AppUpdateFailure? = runBlocking {
        try {
            withTimeout(10_000) { block() }
            null
        } catch (e: AppUpdateException) {
            e.kind
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.stop(0)
        threads.shutdownNow()
    }

    @Test
    fun `latest json first and the api when it is missing or broken`() = runBlocking {
        page("/latest.json", latestJson())
        page("/api", githubRelease(tag = "v1.7.0"))
        assertEquals(17, github.latest()?.versionCode)
        page("/latest.json", "{broken")
        assertEquals("1.7.0", github.latest()?.versionName)
        pages.remove("/latest.json")
        assertEquals("1.7.0", github.latest()?.versionName)
    }

    @Test
    fun `without a digest the hash comes from sha256sums`() = runBlocking {
        page("/api", githubRelease(digest = null))
        page("/sums", "$SHA  Accela.apk\n")
        assertEquals(SHA, github.latest()?.sha256)
        pages.remove("/sums")
        val unverifiable = github.latest()!!
        assertNull(unverifiable.sha256)
        assertTrue("shown, never installed", !unverifiable.installable)
    }

    @Test
    fun `no release is an answer and an error is not`() = runBlocking {
        val none = repository().check()
        assertNull(none.failure)
        assertNull(none.record.latest)
        assertEquals(5_000L, none.record.checkedAtMs)
        page("/api", "rate limited", code = 403)
        assertEquals(AppUpdateFailure.SERVER, repository().check().failure)
        server.stop(0)
        assertEquals(AppUpdateFailure.OFFLINE, repository().check().failure)
    }

    @Test
    fun `the last answer survives a restart and a failure`() = runBlocking {
        page("/latest.json", latestJson())
        repository().apply { check(); markNotified("v1.6.1") }
        val later = repository { throw AppUpdateException(AppUpdateFailure.OFFLINE, "offline") }
        val check = later.check()
        assertEquals(AppUpdateFailure.OFFLINE, check.failure)
        assertEquals("1.6.1", check.record.latest?.versionName)
        assertEquals("v1.6.1", check.record.notifiedTag)
        record.writeText("damaged")
        assertEquals(UpdateRecord(), repository().record())
    }

    @Test
    fun `what was closed and read survives checks and restarts`() = runBlocking {
        page("/latest.json", latestJson())
        record.writeText("""{"checkedAtMs":1,"notifiedTag":"v1.6.0"}""")
        assertNull("written before these fields existed", repository().record().seenVersionCode)
        repository().apply {
            markDismissed("v1.6.1")
            markSeen(17)
            markSeen(16)
            check()
        }
        val later = repository().record()
        assertEquals("v1.6.1", later.dismissedTag)
        assertEquals("a downgrade forgets nothing", 17, later.seenVersionCode)
        assertEquals("v1.6.0", later.notifiedTag)
    }

    @Test
    fun `two checks at once ask once`() = runBlocking {
        val asked = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val repository = repository {
            asked.incrementAndGet()
            gate.await()
            null
        }
        val both = List(2) { async(Dispatchers.Default) { repository.check() } }
        delay(100)
        gate.complete(Unit)
        both.forEach { it.await() }
        assertEquals(1, asked.get())
    }

    @Test
    fun `a good download is kept and reused`() = runBlocking {
        val bytes = ByteArray(300_000) { it.toByte() }
        val info = apk(bytes)
        val repository = repository()
        assertNull(repository.downloaded(info))
        var last = 0L
        val file = repository.download(info) { done, total ->
            last = done
            assertEquals(300_000L, total)
        }
        assertEquals(300_000L, last)
        assertTrue(bytes.contentEquals(file.readBytes()))
        assertNotNull(repository.downloaded(info))
        pages.clear()
        assertEquals("no second transfer", file, repository.download(info) { _, _ -> })
        repository.clearDownloads()
        assertNull(repository.downloaded(info))
    }

    @Test
    fun `a file that is not the published one is deleted`() {
        val bytes = ByteArray(1_000) { 7 }
        assertEquals(AppUpdateFailure.HASH, failure { repository().download(apk(bytes, sha = SHA)) { _, _ -> } })
        val longer = apk(bytes).copy(size = 10)
        assertEquals("stops as soon as it is too long", AppUpdateFailure.HASH, failure { repository().download(longer) { _, _ -> } })
        assertEquals(AppUpdateFailure.HASH, failure { repository().download(apk(bytes).copy(sha256 = null)) { _, _ -> } })
        assertEquals(0, apks.list().orEmpty().size)
    }

    @Test
    fun `no space and no file are told apart`() {
        val info = apk(ByteArray(1_000))
        free = 1_000_000
        assertEquals(AppUpdateFailure.SPACE, failure { repository().download(info) { _, _ -> } })
        free = Long.MAX_VALUE
        pages.clear()
        assertEquals(AppUpdateFailure.SERVER, failure { repository().download(info) { _, _ -> } })
    }

    @Test
    fun `cancelling leaves nothing behind`() = runBlocking {
        slow = true
        val info = apk(ByteArray(400_000))
        val started = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) { repository().download(info) { _, _ -> started.complete(Unit) } }
        withTimeout(5_000) { started.await() }
        withTimeout(2_000) { job.cancelAndJoin() }
        withTimeout(2_000) { while (apks.list().orEmpty().isNotEmpty()) delay(20) }
    }
}
