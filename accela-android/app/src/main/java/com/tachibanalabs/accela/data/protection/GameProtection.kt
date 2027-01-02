package com.tachibanalabs.accela.data.protection

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** What is in a PC game that can keep it from running here. */
data class GameProtection(
    val denuvo: Boolean = false,
    val antiCheat: Boolean = false,
    /** Names of the anti-cheats, as far as anyone said them. */
    val names: List<String> = emptyList(),
    /** The anti-cheat only watches online matches: the game itself opens without it. */
    val onlineOnly: Boolean = false,
) {
    val warns: Boolean get() = denuvo || antiCheat

    /** Whoever says the game has something is believed, and the worse of two answers counts. */
    operator fun plus(other: GameProtection?): GameProtection = if (other == null) this else GameProtection(
        denuvo = denuvo || other.denuvo,
        antiCheat = antiCheat || other.antiCheat,
        names = (names + other.names).distinctBy { it.lowercase() },
        onlineOnly = listOf(this, other).filter { it.antiCheat }.let { all -> all.isNotEmpty() && all.all { it.onlineOnly } },
    )
}

/** The games ACCELA knows to have Denuvo or an anti-cheat, by their number on Steam. */
data class ProtectionList(val updated: String, val games: Map<String, GameProtection>)

object ProtectionListCodec {
    private const val VERSION = "1"
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when it isn't a list this ACCELA can use. */
    fun decode(text: String): ProtectionList? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        if (root.text("version") != VERSION) return null
        val games = (root["games"] as? JsonObject).orEmpty().mapNotNull { (appId, value) ->
            val game = value as? JsonObject ?: return@mapNotNull null
            val names = (game["antiCheat"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            appId to GameProtection(
                denuvo = game.flag("denuvo"),
                antiCheat = names != null,
                names = names.orEmpty(),
                onlineOnly = game.flag("onlineOnly"),
            )
        }.filter { it.second.warns }.toMap()
        return ProtectionList(root.text("updated").orEmpty(), games).takeIf { games.isNotEmpty() }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
}

/** What Steam itself says about a game. The same reading as protection/update.py. */
internal object SteamNotices {
    private val json = Json { ignoreUnknownKeys = true }
    private val title = Regex("""id="appHubAppName"""")
    private val drmNotice = Regex("""class="DRM_notice"\s*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
    private val section = Regex("""class="anticheat_section([^"]*)".*?class="anticheat_name"\s*>(.*?)(?:<span|</div>)""", RegexOption.DOT_MATCHES_ALL)
    private val tags = Regex("<[^>]+>")
    private val blank = Regex("\\s+")
    private val denuvoAntiCheat = Regex("denuvo anti-?cheat", RegexOption.IGNORE_CASE)
    private val nameless = Regex("unknown|custom|in-?house|^none$|^n/?a$|^anti-? ?cheat$", RegexOption.IGNORE_CASE)
    private val aside = Regex(" ?\\([^)]*\\)$")
    private const val LONGEST_NAME = 32

    /** Steam tried the game on a machine of its own without Windows, and the anti-cheat didn't let it run. */
    private const val REFUSED = "TestResult_UnsupportedAntiCheat"

    private val same = mapOf(
        "vac (valve anti-cheat)" to "VAC", "valve anti-cheat" to "VAC", "valve anti-cheat (vac)" to "VAC", "punkbuster" to "PunkBuster",
        "ricochet anti-cheat" to "RICOCHET", "anti-cheat expert (ace)" to "Anti-Cheat Expert", "ea javelin anticheat" to "EA Javelin",
        "ea anticheat" to "EA Javelin", "battleye" to "BattlEye", "easyanticheat" to "Easy Anti-Cheat", "easy anti-cheat" to "Easy Anti-Cheat",
        "easy anticheat" to "Easy Anti-Cheat", "denuvo" to "Denuvo Anti-Cheat", "ricochet" to "RICOCHET", "uncheater" to "UNCHEATER", "crackproof" to "CrackProof",
        "ngs" to "Nexon Game Security", "ace" to "Anti-Cheat Expert", "ea anti cheat" to "EA Javelin", "enforcer" to "Enforcer Anti-Cheat",
    )

    /** Anti-cheats that stop a game from opening where they can't run. */
    private val hard = Regex(
        "easy ?anti|\\beac\\b|battl ?eye|xigncode|game ?guard|nprotect|anti-?cheat expert|\\bace\\b|ricochet|javelin|ea anti|" +
            "hackshield|x-?trap|denuvo|nexon|equ8|faceit|uncheater|hyperion|zakynthos|krafton|neac|sard\\b|tenprotect|crackproof",
        RegexOption.IGNORE_CASE,
    )

    /** The game's page in the store, in English; null when this isn't the page of a game. */
    fun page(html: String): GameProtection? {
        if (!title.containsMatchIn(html)) return null
        // Other notices look the same: accounts the game asks for, and licences to agree to.
        val drm = drmNotice.findAll(html).map { words(it.groupValues[1]) }.filter { "DRM" in it }.joinToString(" ")
        val sections = section.findAll(html).toList()
        val names = sections.mapNotNull { named(words(it.groupValues[2]).trim(' ', '-')) }
        val refused = REFUSED in html
        val deep = refused || sections.any { "nonkernel" !in it.groupValues[1] } || names.any { hard.containsMatchIn(it) }
        val antiCheat = refused || sections.isNotEmpty()
        return GameProtection(
            denuvo = hasDenuvo(drm),
            antiCheat = antiCheat,
            names = names.distinct(),
            onlineOnly = antiCheat && !deep,
        )
    }

    /** One name for each anti-cheat, however it was written; null when it says nothing (some publishers explain it at length). */
    private fun named(written: String): String? {
        val raw = written.replace(Regex("[®™]"), "").trim(' ', '-')
        val name = if (raw.lowercase() in same) raw else aside.replace(raw, "")
        return if (name.isEmpty() || name.length > LONGEST_NAME || nameless.containsMatchIn(name)) null else same[name.lowercase()] ?: name
    }

    /** Steam's short answer about a game, which only knows Denuvo; null when Steam says nothing about the game. */
    fun details(body: String, appId: String): GameProtection? {
        val game = runCatching { (json.parseToJsonElement(body) as? JsonObject)?.get(appId) as? JsonObject }.getOrNull() ?: return null
        val data = game["data"] as? JsonObject ?: return null
        return GameProtection(denuvo = hasDenuvo((data["drm_notice"] as? JsonPrimitive)?.contentOrNull.orEmpty()))
    }

    private fun hasDenuvo(notice: String): Boolean = denuvoAntiCheat.replace(notice, "").contains("denuvo", ignoreCase = true)

    private fun words(markup: String): String = tags.replace(markup, " ").replace("&nbsp;", " ").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace(blank, " ").trim()
}
