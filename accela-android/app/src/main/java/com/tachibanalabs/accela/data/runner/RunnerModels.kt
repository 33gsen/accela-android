package com.tachibanalabs.accela.data.runner

import com.tachibanalabs.accela.data.GameLibraryScanner
import com.tachibanalabs.accela.data.GameNativeRegistrationDetector
import java.io.File

/** The runners ACCELA can open games in. */
enum class RunnerKind(
    /** The name EmuReady files its reports under. */
    val community: String,
    /** Whether it takes a report's configuration from another app. Only GameNative does. */
    val canApplyConfig: Boolean = false,
    /** The one ACCELA tells people to use for PC games. */
    val recommended: Boolean = false,
    /** Games often don't work there, so ACCELA says so before opening it. */
    val experimental: Boolean = false,
) {
    GAMENATIVE("GameNative", canApplyConfig = true, recommended = true),
    GAMEHUB("GameHub"),
    DROIDDECK("DroidDeck", experimental = true),
}

/** The builds of a runner that behave differently when asked to open a game. */
enum class RunnerBuild(val kind: RunnerKind, val title: String) {
    GAMENATIVE(RunnerKind.GAMENATIVE, "GameNative"),

    /** The store app. No confirmed way for another app to start a game in it. */
    GAMEHUB(RunnerKind.GAMEHUB, "GameHub"),
    GAMEHUB_LITE(RunnerKind.GAMEHUB, "GameHub Lite"),
    BANNERHUB(RunnerKind.GAMEHUB, "BannerHub"),
    DROIDDECK(RunnerKind.DROIDDECK, "DroidDeck"),
}

/** A documented way to ask for one game. [InstalledRunner.entries] lists the ones this install answers to. */
enum class RunnerEntry { GAMEHUB_LITE_DETAIL, BANNERHUB_DEEP_LINK, DROIDDECK_PROGRAM }

/** A runner found on this device. */
data class InstalledRunner(
    val build: RunnerBuild,
    val packageName: String,
    /** The app's own name, as the launcher shows it. */
    val label: String,
    /** In the order they are tried. Always empty for GameNative, which has its own launcher. */
    val entries: List<RunnerEntry> = emptyList(),
    /** What the UI calls it; differs from the build's title only when two installs share it. */
    val name: String = build.title,
) {
    val kind: RunnerKind get() = build.kind

    /** Whether this install can be asked for a specific game at all. */
    val opensGames: Boolean get() = kind == RunnerKind.GAMENATIVE || entries.isNotEmpty()

    /** It opens a game by the number it gave it, which the user has to bring from there once. */
    val needsGameId: Boolean get() = kind == RunnerKind.GAMEHUB && opensGames
}

/** A game as the runners see it. */
data class RunnerGame(
    val name: String,
    val path: String,
    /** A Steam AppID. Custom games carry other numbers, which no runner may receive as one. */
    val steamAppId: Int? = null,
)

/** What opening a game in a runner will do, best first. */
enum class RunnerReadiness {
    /** The runner knows this game. */
    READY,

    /** It can be asked for the game, but only the runner knows whether it has it. */
    IF_IN_LIBRARY,

    /** It opens games once they were added to it, and this one was not. */
    NEEDS_ADDING,

    /** It opens, and the rest is up to the user. */
    APP_ONLY,
}

/** Android's answer to an attempt to open a game. Whether the game runs is only visible in the runner. */
enum class RunnerOpenResult { OPENED_GAME, OPENED_APP, FAILED }

/** Finds the Steam AppID of a game folder (reads a few small files). */
object SteamAppIds {
    /** Steam's sample app. Some games ship it in `steam_appid.txt`, and it never names the game. */
    private const val SAMPLE_APP = 480

    /**
     * What the folder says wins over [known], which may be a runner's own number for a custom game.
     * [known] only counts when there is no folder to contradict it.
     */
    fun of(path: String, known: String?): Int? {
        val dir = File(path)
        if (path.isBlank() || !dir.isDirectory) return parse(known)
        return parse(GameLibraryScanner.readMeta(dir)?.appId)
            ?: GameNativeRegistrationDetector.detect(dir)?.takeIf { it.source == "STEAM" }?.appId
            ?: parse(runCatching { File(dir, "steam_appid.txt").takeIf { it.isFile }?.readText() }.getOrNull())?.takeIf { it != SAMPLE_APP }
    }

    fun parse(raw: String?): Int? = raw?.trim()?.takeIf { id -> id.isNotEmpty() && id.all { it in '0'..'9' } }?.toIntOrNull()?.takeIf { it > 0 }
}
