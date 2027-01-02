package com.tachibanalabs.accela.data.protection

import com.tachibanalabs.accela.data.PublishedFile
import com.tachibanalabs.accela.data.PublishedList
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Which games have Denuvo or an anti-cheat. Steam's page of a game is the newest word, and the list ACCELA
 * publishes (protection/games.json) has what Steam doesn't say; the list is also there without an answer from Steam.
 */
class ProtectionRepository(
    file: PublishedFile,
    /** The body at an address of Steam's store; null when there is no such page. Throws without an answer. */
    private val steam: suspend (url: String) -> String?,
    clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val turn = Mutex()
    private val list = PublishedList(file, ProtectionListCodec::decode, ProtectionList::updated, ASK_EVERY_MS, clock)
    private val asked = ConcurrentHashMap<String, GameProtection>()

    suspend fun known(): ProtectionList? = turn.withLock { withContext(io) { list.known() } }

    /** A newer list, when it was time to ask for one. */
    suspend fun newer(): ProtectionList? = turn.withLock { withContext(io) { list.newer() } }

    /** What Steam says about the game right now; null when it didn't answer. An answer is kept until ACCELA closes. */
    suspend fun ask(appId: String): GameProtection? = asked[appId] ?: withContext(io) {
        // The page isn't sold, or shown, everywhere: the short answer comes another way.
        val says = answer("$STORE/app/$appId/?l=english", SteamNotices::page)
            ?: answer("$STORE/api/appdetails?appids=$appId&l=english") { SteamNotices.details(it, appId) }
        says?.also { asked[appId] = it }
    }

    private suspend fun answer(url: String, read: (String) -> GameProtection?): GameProtection? = try {
        steam(url)?.let(read)
    } catch (c: CancellationException) {
        throw c
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val STORE = "https://store.steampowered.com"
        const val ASSET = "protected-games.json"
        const val URL = "https://raw.githubusercontent.com/33gsen/accela-android/main/protection/games.json"
        const val MAX_BYTES = 4L * 1024 * 1024
        const val ASK_EVERY_MS = 4L * 60 * 60 * 1000
    }
}

/** Steam's public store pages, without an account. */
class SteamStorePages(versionName: String, client: OkHttpClient = OkHttpClient()) {
    private val userAgent = "ACCELA-Android/$versionName"
    private val http = client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun get(url: String): String? = runInterruptible {
        val request = Request.Builder().url(url)
            .header("User-Agent", userAgent)
            // Otherwise the page of an adult game only asks for a date of birth.
            .header("Cookie", "birthtime=0; lastagecheckage=1-0-1990; wants_mature_content=1")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val source = response.body.source()
            source.request(MAX_PAGE)
            if (source.buffer.size > MAX_PAGE) null else source.readUtf8()
        }
    }

    private companion object {
        const val MAX_PAGE = 6L * 1024 * 1024
    }
}
