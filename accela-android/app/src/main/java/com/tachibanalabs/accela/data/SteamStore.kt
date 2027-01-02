package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.data.discover.DiscoverGame
import com.tachibanalabs.accela.data.discover.StorePage
import com.tachibanalabs.accela.data.discover.DiscoverTag
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** What the Steam store says about a game in one small answer: what kind of game it is, and its art at full size. */
data class StoreItem(
    val tags: List<String> = emptyList(),
    /** Standing cover (600×900). */
    val posterUrl: String? = null,
    /** Lying cover (920×430). */
    val headerUrl: String? = null,
    /** Wide art without the title. */
    val heroUrl: String? = null,
    /** 16:9 art, whole and with the title. */
    val sceneUrl: String? = null,
    val name: String? = null,
)

/** Reads the store's public answers. No network here, so it can be tested as it is. */
internal object SteamStoreCodec {
    private const val ASSETS = "https://shared.akamai.steamstatic.com/store_item_assets/"
    const val TAGS_SHOWN = 3

    /** Warnings, how many can play and compliments ("Cute", "Great Soundtrack"): true, but not a genre. */
    private val notGenres = setOf(
        12095, 6650, 9130, 4345, 4667, 4182, 3859, 113,
        493, 1669, 1756, 3965, 4136, 4145, 4166, 4175, 4190, 4252, 4305, 4711, 4726, 5411, 5608, 5708, 6426, 6971, 7208, 7481, 11333, 15954,
    )

    /** Steam's own marks for sexual content (3 = adults only, 4 = frequent nudity). */
    private val adult = setOf(3, 4)
    private const val SINGLE_PLAYER = 4182
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun query(appIds: List<String>, language: String): String =
        """{"ids":[${appIds.joinToString(",") { """{"appid":$it}""" }}],"context":{"language":"$language","country_code":"US"},"data_request":{"include_assets":true,"include_tag_count":10}}"""

    /** [count] released games you can play alone, in the order of [sort]; of one kind only with a [tag]. */
    fun chart(sort: Int, start: Int, count: Int, tag: Int? = null): String =
        """{"query":{"start":$start,"count":$count,"sort":$sort,"filters":{"released_only":true,"type_filters":{"include_games":true},"tagids_must_match":[${listOfNotNull(SINGLE_PLAYER, tag).joinToString(",") { "{\"tagids\":[\"$it\"]}" }}]}},""" +
            """"context":{"language":"english","country_code":"US"},"data_request":{"include_assets":true,"include_tag_count":10}}"""

    fun tagNames(body: String): Map<Int, String> = response(body)?.list("tags").orEmpty().mapNotNull { tag ->
        val id = (tag["tagid"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
        tag.text("name")?.let { id to it }
    }.toMap()

    fun item(body: String, appId: String, names: Map<Int, String>): StoreItem? = items(body, names)[appId]

    fun items(body: String, names: Map<Int, String>): Map<String, StoreItem> =
        response(body)?.list("store_items").orEmpty().mapNotNull { item ->
            // Apps the store doesn't show come back as number 0.
            val id = item.text("appid")?.takeIf { it != "0" } ?: return@mapNotNull null
            id to StoreItem(item.genres().mapNotNull(names::get).take(TAGS_SHOWN), item.poster(), item.header(), item.hero(), item.scene(), item.text("name"))
        }.toMap()

    /** The games of a [chart] answer, adult ones left out. */
    fun games(body: String, english: Map<Int, String>, portuguese: Map<Int, String>): List<DiscoverGame> =
        response(body)?.list("store_items").orEmpty().mapNotNull { item ->
            if ((item["content_descriptorids"] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.intOrNull in adult }) return@mapNotNull null
            DiscoverGame(
                appId = item.text("appid") ?: return@mapNotNull null,
                name = item.text("name") ?: return@mapNotNull null,
                tags = item.genres().mapNotNull { id -> english[id]?.let { DiscoverTag(id, it, portuguese[id] ?: it) } }.take(TAGS_SHOWN),
                headerUrl = item.header() ?: return@mapNotNull null,
                posterUrl = item.poster(),
                heroUrl = item.hero(),
                sceneUrl = item.scene(),
            )
        }

    /** One stretch of a [chart]: its games, how many Steam sent and how many there are in all. Null when it isn't one. */
    fun page(body: String, english: Map<Int, String>, portuguese: Map<Int, String>): StorePage? {
        val answer = response(body) ?: return null
        val total = ((answer["metadata"] as? JsonObject)?.get("total_matching_records") as? JsonPrimitive)?.intOrNull ?: return null
        return StorePage(games(body, english, portuguese), answer.list("store_items").size, total)
    }

    /** The store lists them from the most to the least voted. */
    private fun JsonObject.genres(): List<Int> =
        list("tags").mapNotNull { (it["tagid"] as? JsonPrimitive)?.intOrNull }.filterNot { it in notGenres }

    /**
     * Without art from the studio Steam makes its own "portrait.png": the lying cover between blurred
     * bars. The lying cover itself looks better than that.
     */
    private fun JsonObject.poster(): String? {
        val drawn = { name: String -> name.substringAfterLast('/').startsWith("library_") }
        return asset("library_capsule_2x", drawn) ?: asset("library_capsule", drawn)
    }

    private fun JsonObject.header(): String? = asset("header_2x") ?: asset("header")

    private fun JsonObject.scene(): String? = asset("main_capsule_2x") ?: asset("main_capsule")

    private fun JsonObject.hero(): String? = asset("library_hero_2x") ?: asset("library_hero")

    private fun JsonObject.asset(key: String, accept: (String) -> Boolean = { true }): String? {
        val assets = this["assets"] as? JsonObject ?: return null
        val format = assets.text("asset_url_format") ?: return null
        return assets.text(key)?.takeIf(accept)?.let { ASSETS + format.replace("\${FILENAME}", it) }
    }

    private fun response(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()?.get("response") as? JsonObject

    private fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}

/** Kept in memory; a request that failed is asked again the next time the game is opened. */
object SteamStoreRepository {
    private const val API = "https://api.steampowered.com"
    private const val ENGLISH = "english"
    private const val PORTUGUESE = "brazilian"

    /** Steam's own orders: what is hot now, what sells the most, what people like the most. */
    private val CHARTS = listOf(10, 11, 20)
    private const val CHART_PAGE = 200

    /** About half of these games were ever tried on Android, so the lists are read far down. */
    private const val CHART_PAGES = 4
    private const val BATCH = 50

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).callTimeout(5, TimeUnit.SECONDS).build()
    }

    /** The lists are some hundred KB each: a slow connection needs more than five seconds. */
    private val patient: OkHttpClient by lazy { client.newBuilder().callTimeout(25, TimeUnit.SECONDS).build() }
    private val items = ConcurrentHashMap<String, StoreItem>()
    private val _batches = MutableStateFlow(0)

    /** Goes up each time [prepare] learned something: whoever shows a list looks again. */
    val batches: StateFlow<Int> = _batches.asStateFlow()
    private val tagNames = ConcurrentHashMap<String, Map<Int, String>>()

    private fun codeOf(language: AppLanguage) = if (language == AppLanguage.PT_BR) PORTUGUESE else ENGLISH

    fun peek(appId: String?, language: AppLanguage = AppText.language): StoreItem? = appId?.trim()?.let { items["$it:${codeOf(language)}"] }

    /** What the lists already said about these games: their pages don't have to ask again. */
    fun know(games: List<DiscoverGame>) = games.forEach { game ->
        if (game.tags.isEmpty()) return@forEach
        items.putIfAbsent("${game.appId}:$ENGLISH", StoreItem(game.tags.map { it.en }, game.posterUrl, game.headerUrl, game.heroUrl, game.sceneUrl))
        items.putIfAbsent("${game.appId}:$PORTUGUESE", StoreItem(game.tags.map { it.pt }, game.posterUrl, game.headerUrl, game.heroUrl, game.sceneUrl))
    }

    /** A game Steam doesn't have, with the art of ACCELA's own list. */
    fun know(id: String, english: StoreItem, portuguese: StoreItem) {
        items["$id:$ENGLISH"] = english
        items["$id:$PORTUGUESE"] = portuguese
    }

    /** Null when Steam doesn't know the game or can't be reached. Never throws. */
    suspend fun load(appId: String?, language: AppLanguage = AppText.language): StoreItem? {
        val id = appId?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: return peek(appId, language)
        val lang = codeOf(language)
        items["$id:$lang"]?.let { return it }
        return withContext(Dispatchers.IO) {
            coroutineScope {
                val names = async { names(lang) }
                val body = get("IStoreBrowseService/GetItems/v1", "input_json", SteamStoreCodec.query(listOf(id), lang))
                val known = names.await()
                body?.let { SteamStoreCodec.item(it, id, known) }?.also { if (known.isNotEmpty()) items["$id:$lang"] = it }
            }
        }
    }

    /** Asks for many at once, so a list of games has its art before one of them is opened. Never throws. */
    suspend fun prepare(appIds: List<String>, language: AppLanguage = AppText.language) {
        val lang = codeOf(language)
        val ids = appIds.map(String::trim).filter { it.isNotEmpty() && it.all(Char::isDigit) && !items.containsKey("$it:$lang") }.distinct()
        if (ids.isEmpty()) return
        withContext(Dispatchers.IO) {
            val known = names(lang)
            if (known.isEmpty()) return@withContext
            ids.chunked(BATCH).forEach { some ->
                get("IStoreBrowseService/GetItems/v1", "input_json", SteamStoreCodec.query(some, lang), patient)
                    ?.let { SteamStoreCodec.items(it, known) }.orEmpty()
                    .forEach { (id, item) -> items["$id:$lang"] = item }
                _batches.update { it + 1 }
            }
        }
    }

    /** The games people are playing and buying right now, hottest first, each once. Null when Steam can't be reached. */
    suspend fun popular(): List<DiscoverGame>? = withContext(Dispatchers.IO) {
        coroutineScope {
            val english = async { names(ENGLISH) }
            val portuguese = async { names(PORTUGUESE) }
            // The top of every list, then the next stretch of every list: still from the hottest down.
            val bodies = (0 until CHART_PAGES).flatMap { page ->
                CHARTS.map { sort ->
                    async { get("IStoreQueryService/Query/v1", "input_json", SteamStoreCodec.chart(sort, page * CHART_PAGE, CHART_PAGE), patient) }
                }
            }.awaitAll()
            bodies.filterNotNull()
                .flatMap { SteamStoreCodec.games(it, english.await(), portuguese.await()) }
                .distinctBy { it.appId }
                .takeIf { it.isNotEmpty() }
        }
    }

    /** One stretch of everything Steam has of a kind ([tag]), or of everything, hottest first. Null when it can't be reached. */
    suspend fun everything(tag: Int?, start: Int, count: Int): StorePage? = withContext(Dispatchers.IO) {
        coroutineScope {
            val english = async { names(ENGLISH) }
            val portuguese = async { names(PORTUGUESE) }
            get("IStoreQueryService/Query/v1", "input_json", SteamStoreCodec.chart(CHARTS.first(), start, count, tag), patient)
                ?.let { SteamStoreCodec.page(it, english.await(), portuguese.await()) }
        }
    }

    private fun names(lang: String): Map<Int, String> = tagNames[lang]
        ?: get("IStoreService/GetTagList/v1", "language", lang)?.let(SteamStoreCodec::tagNames).orEmpty()
            .also { if (it.isNotEmpty()) tagNames[lang] = it }

    private fun get(method: String, key: String, value: String, http: OkHttpClient = client): String? = runCatching {
        val url = "$API/$method/".toHttpUrl().newBuilder().addQueryParameter(key, value).build()
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }.getOrNull()
}
