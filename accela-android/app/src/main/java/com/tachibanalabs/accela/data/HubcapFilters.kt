package com.tachibanalabs.accela.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.log10

/**
 * Filtros, relevância, ordenação e dedupe do Hubcap — porte fiel de
 * `ui/dialogs/fetchmanifest.py` do ACCELA desktop.
 *
 * Pipeline do desktop (`_search_and_filter_results`):
 *   1. mantém `not _is_blacklisted_result(g)`
 *   2. mantém `not _is_likely_media_variant(g)`
 *   3. mantém `g.get("manifest_available", True) is not False`
 *   4. ordena por `(-relevance_score, game_name.lower())`
 *   5. dedupe por nome normalizado (primeiro vence)
 *   6. resultados sem AppID são ignorados (na UI desktop; aqui já saem do resultado)
 *
 * A busca em si (`HubcapApi.searchGames`) retorna itens brutos; [filterAndRank] aplica o
 * pipeline. `includeHidden = true` ("mostrar ocultos") desliga os filtros 1–3, mantendo
 * ordenação, dedupe e o requisito de AppID.
 */
object HubcapFilters {

    // ---- Constantes portadas literalmente de fetchmanifest.py ---------------------------------

    private val BLACKLIST_PATTERNS: List<String> = listOf(
        """soundtracks?""",
        """sound tracks?""",
        """ost""",
        """original soundtrack""",
        """piano collections?""",
        """orchestras?""",
        """orchestral""",
        """world tour""",
        """concerts?""",
        """videos?""",
        """artbooks?""",
        """graphic novels?""",
        """dlcs?""",
        """demos?""",
        """dedicated server""",
        """servers?""",
        """tools?""",
        """sdks?""",
        """3d print model""",
        """wallpapers?""",
        """digital contents?""",
        """mod organizer""",
        """ultimate collections?""",
        """seekers edition""",
        """trailers?""",
        """shorts?""",
        """teasers?""",
        """the final hours""",
        """season pass(?:es)?""",
        """content packs?""",
        """free editions?""",
        """upgrades?""",
        """mini soundtrack""",
        """extra tracks?""",
        """trial versions?""",
        """beta(?:\s+test)?""",
        """benchmarks?""",
    )

    private val BLACKLIST_NAME_REGEX: Regex =
        Regex("""\b(?:${BLACKLIST_PATTERNS.joinToString("|")})\b""", RegexOption.IGNORE_CASE)

    private val BLACKLIST_META_TOKENS: Set<String> = setOf(
        "dlc",
        "demo",
        "soundtrack",
        "music",
        "video",
        "ost",
        "piano",
        "orchestra",
        "tool",
        "server",
        "sdk",
        "artbook",
        "graphic novel",
        "trailer",
        "short",
        "teaser",
        "season pass",
        "content pack",
        "free edition",
        "upgrade",
        "trial",
        "beta",
        "benchmark",
        "extra tracks",
    )

    private val RESULT_NAME_KEYS: List<String> = listOf("game_name", "name", "title")
    private val RESULT_ID_KEYS: List<String> = listOf("game_id", "appid", "app_id", "id")
    private val RESULT_FLAG_KEYS: List<String> = listOf("is_dlc", "is_demo", "is_tool", "is_server", "is_soundtrack")
    private val RESULT_META_KEYS: List<String> = listOf("type", "app_type", "content_type", "category", "kind")
    private val RESULT_META_LIST_KEYS: List<String> = listOf("tags", "genres", "categories", "types")
    private val RESULT_HEADER_KEYS: List<String> = listOf("header_url", "headerUrl", "header_image", "headerImage")
    private val MANIFEST_SIZE_KEYS: List<String> = listOf("manifest_size", "manifestSize")
    private val MANIFEST_AVAILABLE_KEYS: List<String> = listOf("manifest_available", "manifestAvailable")

    private val LANGUAGE_VARIANT_REGEX: Regex = Regex(
        """\((english|french|german|russian|spanish|italian|japanese|korean|portuguese|polish|turkish|chinese)\)$""",
        RegexOption.IGNORE_CASE,
    )
    private val MEDIA_VARIANT_TOKENS: List<String> =
        listOf("trailer", "short", "teaser", "turrets", "behind the scenes")

    // ---- Extração tolerante de campos --------------------------------------------------------

    private fun JsonElement?.stringOrNull(): String? =
        when (this) {
            null, is JsonNull -> null
            is JsonPrimitive -> content
            else -> null
        }

    /** `game_name` | `name` | `title` — só strings (como `isinstance(value, str)` no desktop). */
    fun extractName(game: JsonObject): String {
        for (key in RESULT_NAME_KEYS) {
            val value = game[key]
            if (value is JsonPrimitive && value !is JsonNull && value.isString) {
                val name = value.content.trim()
                if (name.isNotEmpty()) return name
            }
        }
        return ""
    }

    /** `game_id` | `appid` | `app_id` | `id` — aceita número ou string; nunca `null`. */
    fun extractAppId(game: JsonObject): String {
        for (key in RESULT_ID_KEYS) {
            val value = game[key] ?: continue
            if (value is JsonNull || value !is JsonPrimitive) continue
            val appId = value.content.trim()
            if (appId.isNotEmpty() && !appId.equals("null", ignoreCase = true)) return appId
        }
        return ""
    }

    private fun parseLongTolerant(element: JsonElement?): Long? {
        if (element == null || element is JsonNull || element !is JsonPrimitive) return null
        val content = element.content.trim()
        content.toLongOrNull()?.let { return it }
        content.toDoubleOrNull()?.let { return it.toLong() }
        return null
    }

    private fun parseBoolTolerant(element: JsonElement?): Boolean? {
        if (element == null || element is JsonNull || element !is JsonPrimitive) return null
        element.booleanOrNull?.let { return it }
        element.content.trim().lowercase().let { text ->
            return when (text) {
                "true", "1", "yes", "y", "on" -> true
                "false", "0", "no", "n", "off" -> false
                else -> null
            }
        }
    }

    /** `manifest_size` (int tolerante; ausente/inválido → 0). */
    fun extractManifestSize(game: JsonObject): Long {
        for (key in MANIFEST_SIZE_KEYS) {
            if (game[key] != null && game[key] !is JsonNull) {
                return parseLongTolerant(game[key]) ?: 0L
            }
        }
        return 0L
    }

    /**
     * `manifest_available`: no desktop `g.get("manifest_available", True) is not False`
     * (só `false` esconde). Aqui aceitamos também `"false"`/`0` para tolerar variações da API;
     * ausente/null → disponível.
     */
    fun extractManifestAvailable(game: JsonObject): Boolean {
        val value = MANIFEST_AVAILABLE_KEYS.firstNotNullOfOrNull { key -> game[key]?.takeIf { it !is JsonNull } }
            ?: return true
        return parseBoolTolerant(value) ?: true
    }

    /** Flags booleanas (`is_dlc`, `is_demo`, `is_tool`, `is_server`, `is_soundtrack`). */
    fun extractFlag(game: JsonObject, key: String): Boolean = parseBoolTolerant(game[key]) ?: false

    /** Concatena `type`/`app_type`/`content_type`/`category`/`kind` + `tags`/`genres`/`categories`/`types` em minúsculas. */
    fun extractMetaText(game: JsonObject): String {
        val parts = ArrayList<String>()
        for (key in RESULT_META_KEYS) {
            val value = game[key]
            if (value is JsonPrimitive && value !is JsonNull && value.isString && value.content.isNotEmpty()) {
                parts += value.content.lowercase()
            }
        }
        for (key in RESULT_META_LIST_KEYS) {
            when (val value = game[key]) {
                is JsonPrimitive -> if (value !is JsonNull && value.isString) {
                    parts += value.content.lowercase()
                }
                is JsonArray -> for (item in value) {
                    if (item is JsonNull) continue
                    val text = (item as? JsonPrimitive)?.content ?: item.toString()
                    parts += text.lowercase()
                }
                else -> Unit
            }
        }
        return parts.joinToString(" ")
    }

    private fun extractHeaderUrl(game: JsonObject, appId: String): String {
        for (key in RESULT_HEADER_KEYS) {
            val value = game[key]
            if (value is JsonPrimitive && value !is JsonNull) {
                val text = value.content.trim()
                if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
                    return text
                }
            }
        }
        return steamHeaderUrl(appId)
    }

    /** Converte um objeto JSON bruto do `/library` em [HubcapGame] (tolerante a variações). */
    fun parseGame(game: JsonObject): HubcapGame {
        val appId = extractAppId(game)
        val name = extractName(game)
        return HubcapGame(
            appId = appId,
            name = name,
            headerUrl = extractHeaderUrl(game, appId),
            manifestAvailable = extractManifestAvailable(game),
            manifestSize = extractManifestSize(game),
            isDlc = extractFlag(game, "is_dlc"),
            isDemo = extractFlag(game, "is_demo"),
            isTool = extractFlag(game, "is_tool"),
            isServer = extractFlag(game, "is_server"),
            isSoundtrack = extractFlag(game, "is_soundtrack"),
            metaText = extractMetaText(game),
            raw = game,
        )
    }

    fun parseGames(raw: List<JsonObject>): List<HubcapGame> = raw.map(::parseGame)

    // ---- Blacklist ----------------------------------------------------------------------------

    /** Blacklist de nome (regex `\b(?:...)\b`, case-insensitive — igual ao desktop). */
    fun isBlacklistedName(name: String): Boolean =
        BLACKLIST_NAME_REGEX.containsMatchIn(name.orEmpty().lowercase())

    /** Blacklist de resultado: flags + tokens de meta + nome. */
    fun isBlacklistedResult(game: JsonObject): Boolean {
        for (flagKey in RESULT_FLAG_KEYS) {
            if (extractFlag(game, flagKey)) return true
        }
        val meta = extractMetaText(game)
        if (meta.isNotEmpty() && BLACKLIST_META_TOKENS.any { it in meta }) return true
        return isBlacklistedName(extractName(game))
    }

    /** Blacklist sobre o modelo já parseado (mesma lógica de [isBlacklistedResult]). */
    fun isBlacklisted(game: HubcapGame): Boolean {
        if (game.isDlc || game.isDemo || game.isTool || game.isServer || game.isSoundtrack) return true
        if (game.metaText.isNotEmpty() && BLACKLIST_META_TOKENS.any { it in game.metaText }) return true
        return isBlacklistedName(game.name)
    }

    // ---- Variantes de mídia -------------------------------------------------------------------

    private fun isLikelyMediaVariant(name: String, manifestSize: Long): Boolean {
        val lower = name.lowercase()
        if (lower.isEmpty()) return false
        if (manifestSize <= 0L) return false
        if (manifestSize <= 5000L && LANGUAGE_VARIANT_REGEX.containsMatchIn(lower)) return true
        if (manifestSize <= 2000L && MEDIA_VARIANT_TOKENS.any { it in lower }) return true
        return false
    }

    fun isLikelyMediaVariant(game: JsonObject): Boolean =
        isLikelyMediaVariant(extractName(game), extractManifestSize(game))

    fun isLikelyMediaVariant(game: HubcapGame): Boolean =
        isLikelyMediaVariant(game.name, game.manifestSize)

    // ---- Relevância ---------------------------------------------------------------------------

    /** `re.sub(r"[^a-z0-9]+", " ", value.strip().lower()).strip()` do desktop. */
    fun normalizeForMatch(value: String): String =
        value.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun relevanceScoreFor(rawName: String, manifestSize: Long, query: String): Int {
        if (rawName.isEmpty()) return -100000

        val normalizedName = normalizeForMatch(rawName)
        val normalizedQuery = normalizeForMatch(query)
        if (normalizedQuery.isEmpty()) return 0

        var score = 0
        if (normalizedName == normalizedQuery) score += 5000
        if (normalizedName.startsWith(normalizedQuery)) score += 2500
        if (" $normalizedQuery " in " $normalizedName ") score += 1500

        val nameTokens = normalizedName.split(' ').filter { it.isNotEmpty() }
        val queryTokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
        var tokenHits = 0
        var prefixHits = 0
        for (token in queryTokens) {
            if (token in nameTokens) {
                tokenHits++
            } else if (nameTokens.any { it.startsWith(token) }) {
                prefixHits++
            }
        }
        score += tokenHits * 350
        score += prefixHits * 120
        score -= minOf(700, maxOf(0, normalizedName.length - normalizedQuery.length) * 5)

        if (manifestSize > 0L) {
            // int(math.log10(manifest_size + 1) * 20), limitado a 120
            score += minOf(120, (log10(manifestSize + 1.0) * 20.0).toInt())
        }
        return score
    }

    fun relevanceScore(game: HubcapGame, query: String): Int =
        relevanceScoreFor(game.name, game.manifestSize, query)

    fun relevanceScore(game: JsonObject, query: String): Int =
        relevanceScoreFor(extractName(game), extractManifestSize(game), query)

    /** Ordena por `(-score, nome.lower())`, como `_relevance_sort_key` (sort estável). */
    fun rank(games: List<HubcapGame>, query: String): List<HubcapGame> =
        games.sortedWith(
            compareBy<HubcapGame> { -relevanceScore(it, query) }
                .thenBy { it.name.lowercase() },
        )

    /** Dedupe por nome normalizado; primeiro vence; nomes que normalizam para vazio são descartados. */
    fun dedupeByName(games: List<HubcapGame>): List<HubcapGame> {
        val deduped = ArrayList<HubcapGame>(games.size)
        val seen = HashSet<String>()
        for (game in games) {
            val normalized = normalizeForMatch(game.name)
            if (normalized.isEmpty() || !seen.add(normalized)) continue
            deduped += game
        }
        return deduped
    }

    // ---- Pipeline principal -------------------------------------------------------------------

    /**
     * Aplica o pipeline do ACCELA a itens já parseados.
     *
     * @param includeHidden `true` mostra também itens da blacklist / variantes de mídia /
     *   `manifest_available=false` (mantém ordenação, dedupe e o requisito de AppID).
     */
    fun filterAndRank(
        games: List<HubcapGame>,
        query: String,
        includeHidden: Boolean = false,
    ): HubcapFilterOutcome {
        val rawTotal = games.size
        val candidates = if (includeHidden) {
            games.filter { it.appId.isNotBlank() }
        } else {
            games.filter { game ->
                game.appId.isNotBlank() &&
                    !isBlacklisted(game) &&
                    !isLikelyMediaVariant(game) &&
                    game.manifestAvailable
            }
        }
        val ranked = rank(candidates, query)
        val deduped = dedupeByName(ranked)
        return HubcapFilterOutcome(
            games = deduped,
            rawTotal = rawTotal,
            hiddenCount = (rawTotal - deduped.size).coerceAtLeast(0),
        )
    }

    /** Igual a [filterAndRank], mas a partir dos objetos JSON brutos de `/library`. */
    fun filterAndRankRaw(
        rawGames: List<JsonObject>,
        query: String,
        includeHidden: Boolean = false,
    ): HubcapFilterOutcome = filterAndRank(parseGames(rawGames), query, includeHidden)
}

/** Saída do pipeline de filtros: itens visíveis + contagens para o status ("N ocultos"). */
data class HubcapFilterOutcome(
    val games: List<HubcapGame>,
    val rawTotal: Int,
    val hiddenCount: Int,
)
