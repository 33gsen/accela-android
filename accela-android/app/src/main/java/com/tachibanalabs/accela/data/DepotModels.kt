package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.util.Locale

/**
 * Modelos de depots compartilhados entre engine, data layer e UI (seleção de depots / Palco).
 *
 * O engine (ver `engine/INTEGRATION.md`) devolve a lista de depots do zip em JSON; [DepotListParser]
 * é tolerante a variações de chaves/formato (o contrato canônico está em README-DATA.md). A
 * pré-seleção inteligente (alvo Thor = Windows, idioma neutro/inglês) fica em [DepotSelection].
 */
data class Depot(
    val id: String,
    val name: String = "",
    val description: String = "",
    val sizeBytes: Long = 0L,
    /** SOs crus do engine ("windows", "mac", "linux", "windows,mac", ...) ou `null` se neutro. */
    val os: String? = null,
    /** Idioma ("english", "russian", ...) ou `null` se neutro/multi. */
    val language: String? = null,
    val isDlc: Boolean = false,
    val dlcAppId: String? = null,
    val manifestId: String? = null,
    /** Pré-seleção inteligente (true = marcado por padrão). */
    val recommended: Boolean = true,
    /** Fora do alvo do Thor (ex.: Mac/Linux ou variante em outro idioma); a UI pode ocultar ou mostrar esmaecido. */
    val excluded: Boolean = false,
) {
    val blacklisted: Boolean get() = excluded
    val displayName: String get() = name.ifBlank { tr("Content $id", "Conteúdo $id") }
    val selectedByDefault: Boolean get() = recommended && !excluded
}

/**
 * Resultado do `--list` (ou do `DONE` do engine): appid/nome/capa/build + depots do zip.
 * `typealias DepotListResult = DepotList` mantém compatibilidade com o nome usado pela UI.
 */
data class DepotList(
    val appId: String = "",
    val name: String = "",
    val headerUrl: String? = null,
    val buildId: String? = null,
    val depots: List<Depot> = emptyList(),
    val zipName: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    /** IDs selecionados por padrão pela heurística (fallback: todos, se nenhum recomendado). */
    val defaultSelection: Set<String>
        get() {
            val recommended = depots.filter { it.selectedByDefault }.map { it.id }.toSet()
            return recommended.ifEmpty { depots.map { it.id }.toSet() }
        }

    val totalBytes: Long get() = depots.sumOf { it.sizeBytes }
    val selectedDefaultBytes: Long get() = totalBytes(defaultSelection)

    fun totalBytes(selectedIds: Set<String>): Long =
        depots.filter { it.id in selectedIds }.sumOf { it.sizeBytes }

    fun selected(selectedIds: Set<String>): List<Depot> = depots.filter { it.id in selectedIds }
}

typealias DepotListResult = DepotList

/**
 * The same content chosen for [system]. A package only names its content, and names often leave the
 * system out: what [steam] publishes about each one decides, and the name is what is left without it.
 */
fun DepotList.chosenFor(system: GameSystem, steam: SteamAppInfo?): DepotList =
    if (raw.isEmpty()) this else DepotListParser.parse(raw, system, steam)

/** Something in the package was made for [system]. Windows needs no saying: it is what a game is made for. */
fun DepotList.has(system: GameSystem): Boolean =
    system == GameSystem.WINDOWS || depots.any { system in DepotSelection.systems(it) }

/**
 * Heurística de pré-seleção de depots para o AYN Thor (Windows/GameNative):
 *  - alvo de SO = Windows ou neutro; Mac/Linux são excluídos **se** houver ao menos um depot
 *    Windows/neutro (senão mantém tudo, para nunca deixar a seleção vazia). Uma versão de Android
 *    pode pedir a cópia de Linux ou de Mac: aí o alvo é ela;
 *  - variantes em idioma não-inglês (ex.: "Russian Windows") são excluídas quando existe
 *    alternativa neutra/inglesa; `includeAllOs`/`includeOtherLanguages` desligam cada regra.
 *  - DLCs não são excluídos automaticamente (o usuário decide na tela de depots).
 */
object DepotSelection {

    private val WINDOWS_RE = Regex("""\b(windows?|win(?:32|64)?|w64|win-?x64|dx)\b""", RegexOption.IGNORE_CASE)
    private val MAC_RE = Regex("""\b(mac|macos|osx|os x|darwin|apple)\b""", RegexOption.IGNORE_CASE)
    private val LINUX_RE = Regex("""\b(linux|steamdeck|steam deck|steamos|proton)\b""", RegexOption.IGNORE_CASE)

    private val LANGUAGE_WORDS: Map<String, String> = linkedMapOf(
        "english" to "english", "inglês" to "english", "ingles" to "english", "en" to "english",
        "russian" to "russian", "russo" to "russian", "ru" to "russian",
        "french" to "french", "francês" to "french", "frances" to "french", "fr" to "french",
        "german" to "german", "alemão" to "german", "alemao" to "german", "de" to "german",
        "spanish" to "spanish", "espanhol" to "spanish", "es" to "spanish",
        "italian" to "italian", "italiano" to "italian", "it" to "italian",
        "japanese" to "japanese", "japonês" to "japanese", "japones" to "japanese", "ja" to "japanese",
        "korean" to "korean", "coreano" to "korean", "ko" to "korean",
        "portuguese" to "portuguese", "português" to "portuguese", "portugues" to "portuguese", "pt" to "portuguese",
        "polish" to "polish", "polonês" to "polish", "polones" to "polish", "pl" to "polish",
        "turkish" to "turkish", "turco" to "turkish", "tr" to "turkish",
        "chinese" to "chinese", "chinês" to "chinese", "chines" to "chinese", "zh" to "chinese",
    )

    /** SOs do depot: os que ele declara ou, sem isso, os que o nome e a descrição citam. */
    fun detectOs(depot: Depot): Set<String> = systems(depot).mapTo(LinkedHashSet()) { it.id }

    fun systems(depot: Depot): Set<GameSystem> =
        systemsIn(depot.os.orEmpty()).ifEmpty { systemsIn("${depot.name} ${depot.description}") }

    private fun systemsIn(text: String): Set<GameSystem> = buildSet {
        if (WINDOWS_RE.containsMatchIn(text)) add(GameSystem.WINDOWS)
        if (MAC_RE.containsMatchIn(text)) add(GameSystem.MAC)
        if (LINUX_RE.containsMatchIn(text)) add(GameSystem.LINUX)
    }

    /** Idioma detectado (normalizado em inglês) ou `null` se neutro/inglês/desconhecido. */
    fun detectLanguage(depot: Depot): String? {
        val explicit = depot.language?.trim().orEmpty()
        if (explicit.isNotEmpty()) {
            val lower = explicit.lowercase(Locale.ROOT)
            if (lower in setOf("all", "multi", "multilanguage", "neutral", "none", "english")) return null
            return LANGUAGE_WORDS[lower] ?: lower
        }
        val text = listOfNotNull(depot.name, depot.description).joinToString(" ")
        if (text.isBlank()) return null
        val tokens = text.lowercase(Locale.ROOT).split(Regex("[^a-zà-ÿ0-9]+")).filter { it.isNotEmpty() }
        val found = tokens.mapNotNull { LANGUAGE_WORDS[it] }.distinct()
        if (found.isEmpty()) return null
        if (found.size == 1 && found.first() == "english") return null
        return found.firstOrNull { it != "english" } ?: "english"
    }

    /**
     * Recalcula `recommended`/`excluded` de acordo com a heurística e devolve a lista nova.
     * Preserva os demais campos; a ordem original é mantida.
     */
    fun recommend(
        depots: List<Depot>,
        includeAllOs: Boolean = false,
        includeOtherLanguages: Boolean = false,
        system: GameSystem = GameSystem.WINDOWS,
    ): List<Depot> {
        if (depots.isEmpty()) return depots

        val osInfo = depots.associate { it.id to detectOs(it) }
        val langInfo = depots.associate { it.id to detectLanguage(it) }

        // Só exclui os outros sistemas se existir algum depot do alvo ou neutro.
        val hasTargetOrNeutral = depots.any { d ->
            val os = osInfo[d.id].orEmpty()
            os.isEmpty() || system.id in os
        }
        val osExcluded: Set<String> = if (includeAllOs || !hasTargetOrNeutral) {
            emptySet()
        } else {
            depots.filter { d ->
                val os = osInfo[d.id].orEmpty()
                os.isNotEmpty() && system.id !in os
            }.map { it.id }.toSet()
        }

        // Idioma: exclui não-inglês se houver alternativa neutra/inglesa (e não excluída por SO).
        val hasNeutralLanguage = depots.any { d -> d.id !in osExcluded && langInfo[d.id] == null }
        val langExcluded: Set<String> = if (includeOtherLanguages || !hasNeutralLanguage) {
            emptySet()
        } else {
            depots.filter { d -> d.id !in osExcluded && langInfo[d.id] != null }.map { it.id }.toSet()
        }

        return depots.map { depot ->
            val excluded = depot.id in osExcluded || depot.id in langExcluded
            depot.copy(
                recommended = !excluded,
                excluded = excluded,
                // preserva os/idioma canônicos derivados quando o engine não mandou
                os = depot.os ?: osInfo[depot.id]?.takeIf { it.isNotEmpty() }?.joinToString("+"),
                language = depot.language ?: langInfo[depot.id],
            )
        }
    }

    fun defaultSelection(depots: List<Depot>): Set<String> {
        val recommended = depots.filter { it.selectedByDefault }.map { it.id }.toSet()
        return recommended.ifEmpty { depots.map { it.id }.toSet() }
    }

    fun totalBytes(depots: List<Depot>, selectedIds: Set<String>): Long =
        depots.filter { it.id in selectedIds }.sumOf { it.sizeBytes }
}

/**
 * Parser tolerante do JSON de depots do engine (`--list` / `DONE`) e de `meta.json` (campo `depots`).
 *
 * Formas aceitas:
 *  - `{"appid":"1002300","name":"Fear & Hunger","depots":[{...}, ...]}`
 *  - `{"app_id":1002300,"game_name":"...","depots":{"1002301":{...}}}` (mapa id → depot)
 *  - `[...]` (array de depots) ou `{"data": {...}}` / `{"result": {...}}`
 *  - campos com aliases: `depot_id`/`depotId`/`id`; `size`/`size_bytes`/`sizeBytes`; `os`/`platform`/
 *    `os_list`; `language`/`languages`; `manifest`/`manifest_id`; `dlc`/`is_dlc`/`dlc_app_id`.
 */
object DepotListParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String): DepotList {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return DepotList(zipName = null)
        val element = json.parseToJsonElement(trimmed)
        return parse(element)
    }

    fun parse(element: JsonElement, system: GameSystem = GameSystem.WINDOWS, steam: SteamAppInfo? = null): DepotList {
        return when (element) {
            is JsonObject -> parseRoot(element, system, steam)
            is JsonArray -> DepotList(depots = applyHintsAndRecommend(parseDepotArray(element), system, steam))
            else -> DepotList()
        }
    }

    private fun parseRoot(root: JsonObject, system: GameSystem, steam: SteamAppInfo?): DepotList {
        // Alguns wrappers: {"ok":true,"data":{...}} / {"result":{...}}
        val unwrapped: JsonObject = if (root["depots"] == null && root["depot_list"] == null) {
            (root["data"] as? JsonObject) ?: (root["result"] as? JsonObject) ?: root
        } else {
            root
        }
        val depotsRaw: List<Depot> = when (val depotsEl = unwrapped["depots"] ?: unwrapped["depot_list"] ?: unwrapped["depotList"] ?: unwrapped["options"]) {
            is JsonArray -> parseDepotArray(depotsEl)
            is JsonObject -> parseDepotMap(depotsEl)
            else -> emptyList()
        }
        val appId = firstString(
            unwrapped, "appid", "app_id", "appId", "game_id", "gameId", "steam_appid", "steamAppId",
        ) ?: ""
        val name = firstString(unwrapped, "name", "game_name", "gameName", "title") ?: ""
        val headerUrl = firstString(unwrapped, "header_url", "headerUrl", "header_image", "headerImage")
            ?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: steamHeaderUrl(appId).takeIf { appId.isNotBlank() }
        val buildId = firstString(unwrapped, "buildid", "build_id", "buildId")
        val zipName = firstString(unwrapped, "zip_name", "zipName", "zip", "source_zip", "archive")
        return DepotList(
            appId = appId,
            name = name,
            headerUrl = headerUrl,
            buildId = buildId,
            depots = applyHintsAndRecommend(depotsRaw, system, steam),
            zipName = zipName,
            raw = unwrapped,
        )
    }

    /**
     * Aplica a heurística de [DepotSelection.recommend] respeitando hints explícitos do engine
     * (`selected=false`, `excluded=true`, `blacklisted=true`), que têm prioridade. O sistema e o
     * idioma que a Steam publica valem mais do que os deduzidos do texto.
     */
    private fun applyHintsAndRecommend(raw: List<Depot>, system: GameSystem, steam: SteamAppInfo?): List<Depot> {
        val hintExcluded = raw.filter { it.excluded || !it.recommended }.map { it.id }.toSet()
        val known = raw.map { depot ->
            val published = steam?.depot(depot.id) ?: return@map depot
            depot.copy(
                os = published.os.joinToString(",").ifBlank { depot.os },
                language = published.language ?: depot.language,
            )
        }
        return DepotSelection.recommend(known, system = system).map { depot ->
            if (depot.id in hintExcluded) depot.copy(recommended = false, excluded = true) else depot
        }
    }

    private fun parseDepotArray(array: JsonArray): List<Depot> =
        array.mapNotNull { element ->
            when (element) {
                is JsonObject -> parseDepot(element, null)
                is JsonPrimitive -> element.content.trim().takeIf { it.isNotEmpty() }?.let { id -> Depot(id = id) }
                else -> null
            }
        }

    private fun parseDepotMap(map: JsonObject): List<Depot> =
        map.entries.mapNotNull { (key, value) ->
            when (value) {
                is JsonObject -> parseDepot(value, key)
                is JsonPrimitive -> value.content.trim().takeIf { it.isNotEmpty() }?.let { id ->
                    Depot(id = key, name = "", manifestId = id)
                }
                else -> Depot(id = key, name = "")
            }
        }

    /** Converte um objeto de depot (também usado pelo parser de `meta.json`). */
    internal fun parseDepot(obj: JsonObject, fallbackId: String? = null): Depot? {
        val id = firstString(obj, "id", "depot_id", "depotId", "depotid", "depot")?.trim()
            ?: fallbackId?.trim()
            ?: return null
        if (id.isEmpty()) return null
        val name = firstString(obj, "name", "depot_name", "depotName", "title", "label")?.trim().orEmpty()
        val description = firstString(obj, "description", "desc", "details", "summary", "content", "note")?.trim().orEmpty()
        val os = (obj["os"] ?: obj["operating_system"] ?: obj["operatingSystem"] ?: obj["platform"] ?: obj["os_list"] ?: obj["osList"])
            ?.let { joinStringOrArray(it) }
            ?.takeIf { it.isNotBlank() }
        val language = (obj["language"] ?: obj["languages"] ?: obj["lang"] ?: obj["locale"] ?: obj["language_list"])
            ?.let { joinStringOrArray(it) }
            ?.takeIf { it.isNotBlank() && !it.equals("all", ignoreCase = true) && !it.equals("multi", ignoreCase = true) }
        val dlcAppId = firstString(obj, "dlc_app_id", "dlcAppId", "dlcAppID")?.trim()?.takeIf { it.isNotEmpty() && it != "0" && it != "-1" }
        val isDlc = parseBool(obj["is_dlc"] ?: obj["dlc"] ?: obj["isDlc"] ?: obj["isDLC"]) ?: (dlcAppId != null)
        val manifestId = firstString(obj, "manifest_id", "manifestId", "manifest", "manifestid", "manifestID")?.trim()?.takeIf { it.isNotEmpty() }
        val size = parseBytes(obj["size_bytes"] ?: obj["sizeBytes"] ?: obj["size"] ?: obj["total_size"] ?: obj["totalSize"] ?: obj["bytes"] ?: obj["download_size"])
        val selectedHint = parseBool(obj["selected"] ?: obj["default"] ?: obj["recommended"] ?: obj["preselected"])
        val excludedHint = parseBool(obj["excluded"] ?: obj["blacklisted"] ?: obj["skip"])
        val depot = Depot(
            id = id,
            name = name,
            description = description,
            sizeBytes = size,
            os = os,
            language = language,
            isDlc = isDlc,
            dlcAppId = dlcAppId,
            manifestId = manifestId,
            recommended = selectedHint ?: true,
            excluded = excludedHint ?: false,
        )
        // Hints explícitos do engine têm prioridade: se veio `selected=false`/`excluded=true`,
        // preservamos como exclusão na hora de recomendar.
        return depot
    }

    // ---- helpers -------------------------------------------------------------------------

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val value = obj[key] ?: continue
            if (value is JsonNull || value !is JsonPrimitive) continue
            val text = value.content.trim()
            if (text.isNotEmpty()) return text
        }
        return null
    }

    private fun joinStringOrArray(element: JsonElement): String? = when (element) {
        is JsonNull -> null
        is JsonPrimitive -> element.content.trim().takeIf { it.isNotEmpty() }
        is JsonArray -> element.mapNotNull { item ->
            if (item is JsonNull || item !is JsonPrimitive) null else item.content.trim().takeIf { it.isNotEmpty() }
        }.distinct().joinToString(", ").takeIf { it.isNotEmpty() }
        else -> null
    }

    private fun parseBool(element: JsonElement?): Boolean? {
        if (element == null || element is JsonNull || element !is JsonPrimitive) return null
        element.booleanOrNull?.let { return it }
        return when (element.content.trim().lowercase(Locale.ROOT)) {
            "true", "1", "yes", "y", "on" -> true
            "false", "0", "no", "n", "off" -> false
            else -> null
        }
    }

    /** Tamanho em bytes: aceita número, string numérica ou rótulo humano ("0.95 GB", "1019 MB", "1,4 GB"). */
    internal fun parseBytes(element: JsonElement?): Long {
        if (element == null || element is JsonNull || element !is JsonPrimitive) return 0L
        val text = element.content.trim()
        if (text.isEmpty()) return 0L
        text.toLongOrNull()?.let { return it.coerceAtLeast(0L) }
        // "1.234,5 MB" (pt-BR) ou "1,234.5 MB" (en) — se ambos os separadores existirem, o último é o decimal.
        var normalized = text.replace(Regex("""\s+"""), " ").trim()
        val lastComma = normalized.lastIndexOf(',')
        val lastDot = normalized.lastIndexOf('.')
        normalized = when {
            lastComma >= 0 && lastDot >= 0 -> if (lastComma > lastDot) {
                normalized.replace(".", "").replace(',', '.')
            } else {
                normalized.replace(",", "")
            }
            lastComma >= 0 -> normalized.replace(',', '.')
            else -> normalized
        }
        val match = Regex(
            """^([0-9]+(?:\.[0-9]+)?)\s*(b|kb|kib|k|mb|mib|m|gb|gib|g|tb|tib|t)?$""",
            RegexOption.IGNORE_CASE,
        ).find(normalized)
        if (match != null) {
            val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
            val multiplier = when (match.groupValues[2].lowercase(Locale.ROOT)) {
                "kb", "kib", "k" -> 1024.0
                "mb", "mib", "m" -> 1024.0 * 1024.0
                "gb", "gib", "g" -> 1024.0 * 1024.0 * 1024.0
                "tb", "tib", "t" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
                else -> 1.0
            }
            return (value * multiplier).toLong().coerceAtLeast(0L)
        }
        return 0L
    }
}
