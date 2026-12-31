package com.tachibanalabs.accela.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Estado do Goldberg detectado na pasta do jogo (`steam_settings/`, `steam_appid.txt`, `*.valve`). */
enum class GoldbergStatus { APPLIED, NOT_APPLIED }

/** Evidências de Goldberg encontradas na pasta do jogo (úteis para diagnóstico/log). */
data class GoldbergDetection(
    val steamSettingsDir: Boolean = false,
    val steamAppIdTxt: Boolean = false,
    /** Backups `steam_api*.dll.valve` / `libsteam_api*.so.valve` (caminhos relativos à pasta do jogo). */
    val valveBackups: List<String> = emptyList(),
    /** DLLs/SOs de Steam API presentes (originais ou substituídas pelo Goldberg). */
    val steamApiFiles: List<String> = emptyList(),
) {
    /** Heurística do spec: qualquer indicador (`steam_settings/`, `steam_appid.txt`, `.valve`) = aplicado. */
    val applied: Boolean get() = steamSettingsDir || steamAppIdTxt || valveBackups.isNotEmpty()
    val hasValveBackup: Boolean get() = valveBackups.isNotEmpty()
}

/**
 * Registro do jogo no GameNative (lido de `<jogo>/.gamenative` e/ou dos arquivos de exportação
 * `<Nome>.pcgame` / `<Nome>.steam` em `/sdcard/Games/Pc`). Permite abrir o jogo direto via
 * `app.gamenative.LAUNCH_GAME` quando ele já foi adicionado ao GameNative (ver [GameNativeLauncher]).
 */
data class GameNativeRegistration(
    val appId: Int,
    /** `CUSTOM_GAME`, `STEAM`, `GOG`, `EPIC`, `AMAZON`, `EA`, `UBISOFT` (GameSource do GameNative). */
    val source: String,
    /** Onde o registro foi encontrado: `.gamenative` ou `export:<arquivo>`. */
    val evidence: String,
    /** `gamenative://run?appid=...&gamesource=...` (fallback do intent LAUNCH_GAME). */
    val runUri: String = buildGameNativeRunUri(appId, source),
)

/** Monta `gamenative://run?appid=<id>&gamesource=<SOURCE>` (suportado pelo GameNative 1.4.1). */
fun buildGameNativeRunUri(appId: Int, source: String): String =
    "gamenative://run?appid=$appId&gamesource=${source.uppercase()}"

/**
 * Metadados persistidos em `<jogo>/.accela/meta.json` (canônico; leitura tolerante a aliases).
 *
 * Chaves canônicas escritas: `appid`, `name`, `header_url`, `depots`, `manifests`, `buildid`,
 * `goldberg`, `steamless`, `size`, `installed_at`, `updated_at`, `source`, `zip_name`,
 * `available_depots` (ids que o zip oferecia; ver [GameUpdatePolicy]), `system` (só quando a cópia não
 * é a de Windows), `port` e `prepared` (versões de Android; ver `data/ports`).
 * A leitura aceita `app_id`/`appId`, `headerUrl`, `build_id`, `total_size`, `installedAt`, etc.
 */
data class GameMeta(
    val appId: String = "",
    val name: String = "",
    val headerUrl: String? = null,
    val depots: List<Depot> = emptyList(),
    val manifests: List<String> = emptyList(),
    val buildId: String? = null,
    val goldberg: Boolean? = null,
    val steamless: Boolean? = null,
    val sizeBytes: Long? = null,
    /** ISO-8601 UTC (ex.: `2026-12-16T21:02:00Z`). */
    val installedAt: String? = null,
    val installedAtMillis: Long? = null,
    val updatedAt: String? = null,
    /** Origem: `"hubcap"` (zip baixado da API), `"zip"` (zip local) ou `"accela"`. */
    val source: String? = null,
    val zipName: String? = null,
    /** Depots que o zip do Hubcap oferecia na instalação/atualização (vazio em metas antigos). */
    val availableDepots: List<String> = emptyList(),
    val system: GameSystem = GameSystem.WINDOWS,
    /** Versão de Android para a qual a cópia foi baixada. */
    val port: String? = null,
    /** Versões de Android com os arquivos já feitos a partir desta pasta → build usado. */
    val prepared: Map<String, String> = emptyMap(),
)

/** Codec JSON tolerante de `<jogo>/.accela/meta.json`. */
object GameMetaCodec {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** Decodifica `meta.json`; retorna `null` se o texto não for um objeto JSON válido. */
    fun decode(text: String): GameMeta? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val obj = runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return null
        return decode(obj)
    }

    fun decode(obj: JsonObject): GameMeta {
        val appId = firstString(obj, "appid", "app_id", "appId", "steam_appid", "game_id")?.trim().orEmpty()
        val name = firstString(obj, "name", "game_name", "gameName", "title")?.trim().orEmpty()

        val depots = when (val depotsEl = obj["depots"] ?: obj["depot_list"] ?: obj["selected_depots"]) {
            is JsonArray -> depotsEl.mapNotNull { item ->
                when (item) {
                    is JsonObject -> DepotListParser.parseDepot(item)
                    is JsonPrimitive -> item.content.trim().takeIf { it.isNotEmpty() }?.let { Depot(id = it) }
                    else -> null
                }
            }
            is JsonObject -> depotsEl.entries.mapNotNull { (key, value) ->
                when (value) {
                    is JsonObject -> DepotListParser.parseDepot(value, key)
                    is JsonPrimitive -> Depot(id = key, name = "", manifestId = value.content.trim().takeIf { it.isNotEmpty() })
                    else -> Depot(id = key)
                }
            }
            else -> emptyList()
        }.let { raw ->
            // No meta.json os hints recommended/excluded já foram decididos; recalcula só se ausentes.
            if (raw.any { it.excluded }) raw else DepotSelection.recommend(raw)
        }

        val manifests: List<String> = when (val manifestsEl = obj["manifests"] ?: obj["manifest_files"] ?: obj["manifest_ids"]) {
            is JsonArray -> manifestsEl.mapNotNull { item ->
                when (item) {
                    is JsonPrimitive -> item.content.trim().takeIf { it.isNotEmpty() }
                    is JsonObject -> firstString(item, "manifest_id", "manifest", "id", "name", "file", "filename")?.trim()?.takeIf { it.isNotEmpty() }
                    else -> null
                }
            }
            is JsonPrimitive -> manifestsEl.content.trim().takeIf { it.isNotEmpty() }?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: emptyList()
            else -> emptyList()
        }

        val installed = parseTimestamp(obj["installed_at"] ?: obj["installedAt"] ?: obj["installed"] ?: obj["date"])
        val updated = parseTimestamp(obj["updated_at"] ?: obj["updatedAt"] ?: obj["updated"])

        return GameMeta(
            appId = appId,
            name = name,
            headerUrl = firstString(obj, "header_url", "headerUrl", "header_image", "headerImage")
                ?.trim()
                ?.takeIf { it.startsWith("http", ignoreCase = true) },
            depots = depots,
            manifests = manifests,
            buildId = firstString(obj, "buildid", "build_id", "buildId")?.trim()?.takeIf { it.isNotEmpty() },
            goldberg = parseBool(obj["goldberg"] ?: obj["goldberg_applied"] ?: obj["goldbergApplied"]),
            steamless = parseBool(obj["steamless"] ?: obj["steamless_applied"] ?: obj["steamlessApplied"]),
            sizeBytes = (obj["size"] ?: obj["size_bytes"] ?: obj["sizeBytes"] ?: obj["total_size"])?.let { DepotListParser.parseBytes(it) }
                ?.takeIf { it > 0L },
            installedAt = installed?.first,
            installedAtMillis = installed?.second,
            updatedAt = updated?.first,
            source = firstString(obj, "source", "origin", "game_source")?.trim()?.takeIf { it.isNotEmpty() },
            zipName = firstString(obj, "zip_name", "zipName", "zip", "archive")?.trim()?.takeIf { it.isNotEmpty() },
            availableDepots = (obj["available_depots"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf { id -> id.isNotEmpty() } },
            system = GameSystem.of(firstString(obj, "system")) ?: GameSystem.WINDOWS,
            port = firstString(obj, "port")?.trim(),
            prepared = (obj["prepared"] as? JsonObject).orEmpty()
                .mapNotNull { (repo, build) -> (build as? JsonPrimitive)?.let { repo to it.content } }.toMap(),
        )
    }

    /** Serializa no formato canônico (chaves snake_case; pretty-printed para inspeção). */
    fun encode(meta: GameMeta): String {
        val obj = buildJsonObject {
            put("appid", meta.appId)
            put("name", meta.name)
            meta.headerUrl?.takeIf { it.isNotBlank() }?.let { put("header_url", it) }
            put(
                "depots",
                buildJsonArray {
                    meta.depots.forEach { depot ->
                        add(
                            buildJsonObject {
                                put("id", depot.id)
                                if (depot.name.isNotBlank()) put("name", depot.name)
                                if (depot.description.isNotBlank()) put("description", depot.description)
                                if (depot.sizeBytes > 0L) put("size", depot.sizeBytes)
                                depot.os?.takeIf { it.isNotBlank() }?.let { put("os", it) }
                                depot.language?.takeIf { it.isNotBlank() }?.let { put("language", it) }
                                if (depot.isDlc) put("is_dlc", true)
                                depot.dlcAppId?.takeIf { it.isNotBlank() }?.let { put("dlc_app_id", it) }
                                depot.manifestId?.takeIf { it.isNotBlank() }?.let { put("manifest_id", it) }
                            },
                        )
                    }
                },
            )
            put(
                "manifests",
                buildJsonArray { meta.manifests.forEach { add(JsonPrimitive(it)) } },
            )
            meta.buildId?.takeIf { it.isNotBlank() }?.let { put("buildid", it) }
            meta.goldberg?.let { put("goldberg", it) }
            meta.steamless?.let { put("steamless", it) }
            meta.sizeBytes?.takeIf { it > 0L }?.let { put("size", it) }
            (meta.installedAt ?: meta.installedAtMillis?.let { isoOf(it) })?.let { put("installed_at", it) }
            (meta.updatedAt ?: isoOf(System.currentTimeMillis()))?.let { put("updated_at", it) }
            meta.source?.takeIf { it.isNotBlank() }?.let { put("source", it) }
            meta.zipName?.takeIf { it.isNotBlank() }?.let { put("zip_name", it) }
            if (meta.availableDepots.isNotEmpty()) {
                put("available_depots", buildJsonArray { meta.availableDepots.forEach { add(JsonPrimitive(it)) } })
            }
            if (meta.system != GameSystem.WINDOWS) put("system", meta.system.id)
            meta.port?.let { put("port", it) }
            if (meta.prepared.isNotEmpty()) put("prepared", buildJsonObject { meta.prepared.forEach { (repo, build) -> put(repo, build) } })
        }
        return prettyJson.encodeToString(JsonElement.serializer(), obj)
    }

    private fun isoOf(millis: Long): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(millis))

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val value = obj[key] ?: continue
            if (value is JsonNull || value !is JsonPrimitive) continue
            val text = value.content.trim()
            if (text.isNotEmpty()) return text
        }
        return null
    }

    private fun parseBool(element: JsonElement?): Boolean? {
        if (element == null || element is JsonNull || element !is JsonPrimitive) return null
        element.booleanOrNull?.let { return it }
        return when (element.content.trim().lowercase()) {
            "true", "1", "yes", "y", "on" -> true
            "false", "0", "no", "n", "off" -> false
            else -> null
        }
    }
}

/**
 * Jogo da Biblioteca (pasta em `/sdcard/Games/Pc` ou destino configurado).
 *
 * Campos estáveis para a UI: [name], [appId] (Steam AppID, quando conhecido), [path], [sizeBytes],
 * [goldberg]/[goldbergApplied], [steamless], [headerUrl], [coverPath], [depots]/[manifests],
 * [buildId], [installedAt]/[installedAtMillis], [gameNative] (registro no GameNative, se houver).
 * Jogos pré-existentes sem `.accela/meta.json` também aparecem (`hasMeta=false`), com `appId`
 * enriquecido de `<pasta>.steam` quando disponível e `gameNative` detectado de `.gamenative`/`.pcgame`.
 */
data class GameItem(
    val path: String,
    val name: String,
    val appId: String? = null,
    val headerUrl: String? = null,
    val coverPath: String? = null,
    val sizeBytes: Long = 0L,
    val installedAt: String? = null,
    val installedAtMillis: Long = 0L,
    val goldberg: GoldbergStatus = GoldbergStatus.NOT_APPLIED,
    val goldbergDetection: GoldbergDetection? = null,
    val steamless: Boolean? = null,
    val depots: List<Depot> = emptyList(),
    val manifests: List<String> = emptyList(),
    val buildId: String? = null,
    val hasMeta: Boolean = false,
    val hasExecutable: Boolean = false,
    val readyToPlay: Boolean = true,
    val gameNative: GameNativeRegistration? = null,
    val meta: GameMeta? = null,
) {
    val dir: java.io.File get() = java.io.File(path)
    val goldbergApplied: Boolean get() = goldberg == GoldbergStatus.APPLIED
    val isAccelaManaged: Boolean get() = hasMeta
    val depotsTotalBytes: Long get() = depots.sumOf { it.sizeBytes }
}

/** Resultado de uma varredura da biblioteca (tolerante a pasta inexistente/permissão negada). */
data class LibraryScanResult(
    val root: String,
    val games: List<GameItem> = emptyList(),
    val errors: List<String> = emptyList(),
    val accessible: Boolean = true,
    val scannedAtMillis: Long = System.currentTimeMillis(),
) {
    val totalBytes: Long get() = games.sumOf { it.sizeBytes }
    val count: Int get() = games.size
}
