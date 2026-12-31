package com.tachibanalabs.accela.data.ports

import com.tachibanalabs.accela.data.GameSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** What an Android version asks for besides its app. */
enum class PortNeed {
    /** The game's files, which ACCELA downloads ([PortVersion.system] says which copy). */
    GAME,

    /** Nothing: the app is the whole game, or gets it by itself. */
    NOTHING,

    /** The player's Steam account, asked by the app itself. */
    ACCOUNT,

    /** Steps that only the project's page explains. */
    PAGE,

    /** A copy ACCELA doesn't have ([PortVersion.copy] says which). */
    OWN,
}

/** How the game's files reach the app. */
enum class PortHandover {
    /** The app asks for the game's folder. */
    FOLDER,

    /** The app asks for one of its files. */
    FILE,

    /** The app asks for a .zip with the files, which ACCELA makes. */
    ZIP,

    /** The app looks in a folder of the shared storage, and ACCELA puts them there. */
    PLACE,

    /** The app looks in its own folder, which newer Androids close to every other app. */
    HAND,
}

data class PortTake(
    val how: PortHandover,
    /** The folder inside the game to point at, when it isn't the game's own. */
    val inside: String? = null,
    /** Where the files go, from the root of the shared storage. */
    val to: String? = null,
    /** Which files; every one when empty. */
    val what: List<String> = emptyList(),
)

data class PortApk(val url: String, val size: Long, val sha256: String? = null)

/** What makes a version different from the others of the same game. */
data class PortLine(val en: String, val pt: String)

/** One Android version of a game, as published by its project. */
data class PortVersion(
    /** `owner/project`: the version's name everywhere outside the screen. */
    val repo: String,
    val name: String,
    val by: String,
    val need: PortNeed,
    val system: GameSystem = GameSystem.WINDOWS,
    /** Which copy [PortNeed.OWN] is about: "GOG", "xbox360"… */
    val copy: String? = null,
    val take: PortTake? = null,
    /** It only reads the prepared .exe. */
    val clean: Boolean = false,
    val twoScreens: Boolean = false,
    val line: PortLine? = null,
    val packageName: String,
    val signer: String,
    val stars: Int = 0,
    val downloads: Long = 0,
    val version: String = "",
    /** The day it was published, as `2026-12-31`. */
    val date: String = "",
    /** Tells this game's app from the others the project publishes together. */
    val pick: String? = null,
    val apk: PortApk,
) {
    val page: String get() = "https://github.com/$repo"

    /** It runs on the ROM of a console. */
    val isConsole: Boolean get() = need == PortNeed.OWN && copy in CONSOLES

    /** ACCELA has everything this version needs. */
    val isComplete: Boolean get() = need == PortNeed.GAME || need == PortNeed.NOTHING
}

private val CONSOLES = setOf("ps2", "ps3", "switch", "xbox", "xbox360")

data class PortGame(val appId: String, val name: String, val versions: List<PortVersion>)

data class PortCatalog(val updated: String = "", val games: Map<String, PortGame> = emptyMap())

/**
 * Reads `recomps/recomps.json`. An older ACCELA will meet newer lists: a version it can't read is left
 * out, and one that asks for something it doesn't know sends the person to the project's page.
 */
object PortCatalogCodec {
    private const val SCHEMA = 1
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when it isn't a list this version can use. */
    fun decode(text: String): PortCatalog? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        if (root.int("schema") != SCHEMA) return null
        val games = (root["games"] as? JsonObject).orEmpty().mapNotNull { (appId, value) ->
            val game = value as? JsonObject ?: return@mapNotNull null
            val versions = (game["versions"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::version) }
            if (versions.isEmpty()) null else appId to PortGame(appId, game.text("name").orEmpty(), versions)
        }.toMap()
        return PortCatalog(updated = root.text("updated").orEmpty(), games = games)
    }

    private fun version(raw: JsonObject): PortVersion? {
        val apk = (raw["apk"] as? JsonObject)?.let { a ->
            val url = a.text("url")?.takeIf { it.startsWith("https://") } ?: return null
            PortApk(url, a.long("size")?.takeIf { it > 0L } ?: return null, a.text("sha256"))
        } ?: return null
        val repo = raw.text("repo") ?: return null
        val needs = raw.text("needs").orEmpty()
        val system = GameSystem.of(needs)
        val take = (raw["take"] as? JsonObject)?.let(::take)
        val need = when {
            system != null -> if (take != null) PortNeed.GAME else PortNeed.PAGE
            needs == "none" -> PortNeed.NOTHING
            needs == "account" -> PortNeed.ACCOUNT
            needs.startsWith("own:") || needs.startsWith("console:") -> PortNeed.OWN
            else -> PortNeed.PAGE
        }
        return PortVersion(
            repo = repo,
            name = raw.text("name") ?: return null,
            by = raw.text("by") ?: repo.substringBefore('/'),
            need = need,
            system = system ?: GameSystem.WINDOWS,
            copy = needs.substringAfter(':', "").ifBlank { null },
            take = take.takeIf { need == PortNeed.GAME },
            clean = raw.flag("clean"),
            twoScreens = raw.int("screens") == 2,
            line = (raw["line"] as? JsonObject)?.let { l -> l.text("en")?.let { en -> PortLine(en, l.text("pt") ?: en) } },
            packageName = raw.text("package") ?: return null,
            signer = raw.text("signer")?.lowercase() ?: return null,
            stars = raw.int("stars") ?: 0,
            downloads = raw.long("downloads") ?: 0L,
            version = raw.text("version").orEmpty(),
            date = raw.text("date").orEmpty(),
            pick = raw.text("pick"),
            apk = apk,
        )
    }

    private fun take(raw: JsonObject): PortTake? {
        val how = PortHandover.entries.firstOrNull { it.name.equals(raw.text("as"), ignoreCase = true) } ?: return null
        val to = raw.text("to")?.trim('/')
        val what = (raw["what"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val unusable = (how == PortHandover.PLACE && (to == null || !isInside(to))) || (how == PortHandover.FILE && what.isEmpty())
        return if (unusable) null else PortTake(how, raw.text("in"), to, what)
    }

    /** The list decides where files are written: never out of the folder it names. */
    private fun isInside(path: String): Boolean = path.isNotBlank() && path.split('/').none { it.isBlank() || it == "." || it == ".." }

    private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key] as? JsonPrimitive
    private fun JsonObject.text(key: String): String? = primitive(key)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    private fun JsonObject.int(key: String): Int? = primitive(key)?.intOrNull
    private fun JsonObject.long(key: String): Long? = primitive(key)?.longOrNull
    private fun JsonObject.flag(key: String): Boolean = primitive(key)?.booleanOrNull == true
}
