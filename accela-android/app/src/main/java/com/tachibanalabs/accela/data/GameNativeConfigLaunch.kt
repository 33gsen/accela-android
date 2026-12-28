package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.util.SemVer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Why a report's configuration can't be opened in GameNative here. */
enum class ConfigLaunchBlock { NOT_IN_LIBRARY, NOT_INSTALLED, UNSUPPORTED_VERSION, NOT_REGISTERED }

/** Answer of [GameNativeLauncher.launchWithConfig]. */
sealed interface ConfigLaunchResult {
    /** Android delivered the intent. Whether the game really starts is only visible in GameNative. */
    data object Opened : ConfigLaunchResult
    data object NotInstalled : ConfigLaunchResult
    data object NotRegistered : ConfigLaunchResult
    data object UnsupportedVersion : ConfigLaunchResult

    /** Unusable configuration, or Android refused to open GameNative. */
    data object Failed : ConfigLaunchResult
}

/** Keys of a configuration, split by what GameNative reads from a launch intent. */
data class ConfigKeys(val applied: Set<String>, val ignored: Set<String>)

/**
 * Launching a game with a configuration (`container_config`), as GameNative 1.3.0 and later accept
 * it: applied to that run only, and on exit GameNative asks whether to keep it.
 */
object GameNativeConfigLaunch {
    private val MIN_VERSION = SemVer(listOf(1, 3, 0))

    /** GameNative drops a larger configuration without a word. */
    const val MAX_BYTES = 50_000

    /** What GameNative reads from the intent; every other key is ignored by it. */
    val LAUNCH_KEYS: Set<String> = setOf(
        "screenSize", "dxwrapper", "dxwrapperConfig", "audioDriver", "envVars", "execArgs",
        "graphicsDriver", "graphicsDriverVersion", "box64Version", "box64Preset", "box86Version", "box86Preset",
        "cpuList", "cpuListWoW64", "wow64Mode", "startupSelection", "wincomponents", "drives", "csmt",
        "videoMemorySize", "videoPciDeviceID", "offScreenRenderingMode", "strictShaderMath", "shaderBackend",
        "useGLSL", "sdlControllerAPI", "enableXInput", "enableDInput", "dinputMapperType", "disableMouseInput",
        "mouseWarpOverride", "suspendPolicy", "desktopTheme", "launchRealSteam", "launchBionicSteam", "showFPS",
        "name", "executablePath", "installPath",
    )

    fun supportsConfig(versionName: String?): Boolean = SemVer.parse(versionName)?.let { it >= MIN_VERSION } == true

    /** Null when GameNative could not use [configJson] at all. */
    fun keys(configJson: String): ConfigKeys? {
        if (configJson.toByteArray().size > MAX_BYTES) return null
        val root = runCatching { Json.parseToJsonElement(configJson) as? JsonObject }.getOrNull() ?: return null
        val (applied, ignored) = root.keys.partition { it in LAUNCH_KEYS }
        return if (applied.isEmpty()) null else ConfigKeys(applied.toSet(), ignored.toSet())
    }

    /** Null = ready. [versionName] null = not installed. */
    fun block(inLibrary: Boolean, installed: Boolean, versionName: String?, registered: Boolean): ConfigLaunchBlock? = when {
        !inLibrary -> ConfigLaunchBlock.NOT_IN_LIBRARY
        !installed -> ConfigLaunchBlock.NOT_INSTALLED
        !supportsConfig(versionName) -> ConfigLaunchBlock.UNSUPPORTED_VERSION
        !registered -> ConfigLaunchBlock.NOT_REGISTERED
        else -> null
    }

    /** Extras of the launch intent. The configuration goes exactly as EmuReady wrote it. */
    fun extras(registration: GameNativeRegistration, configJson: String): Map<String, Any> = mapOf(
        "game_source" to (registration.source.uppercase().takeIf { it in GAMENATIVE_SOURCES } ?: "CUSTOM_GAME"),
        "app_id" to registration.appId,
        "container_config" to configJson,
    )
}
