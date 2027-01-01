package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.util.SemVer
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What is missing to use a report's configuration in GameNative here. */
enum class ConfigLaunchBlock {
    NOT_IN_LIBRARY,
    NOT_INSTALLED,
    UNSUPPORTED_VERSION,

    /** No reason to stop: adding the game there is the first of the steps. */
    NOT_REGISTERED,
}

/** Answer of [GameNativeLauncher.offerConfig]. */
sealed interface ConfigLaunchResult {
    /** The file is waiting in the file picker and GameNative is open. The rest happens there. */
    data object Opened : ConfigLaunchResult
    data object NotInstalled : ConfigLaunchResult
    data object UnsupportedVersion : ConfigLaunchResult

    /** Unusable configuration, no room for the file, or Android refused to open GameNative. */
    data object Failed : ConfigLaunchResult
}

/**
 * A report's configuration as a file for GameNative's own "Import config", the only way in that keeps
 * all of it. Its launch intent (`container_config`) must not be used: it has no Wine version, emulator
 * or video driver, so a game opened there for the first time is stored with a Wine that isn't
 * installed and never starts, and a game it already knows runs without the configuration
 * (GameNative 1.4.3, tried on a device on 2027-01-01).
 */
object GameNativeConfigFile {
    private val MIN_VERSION = SemVer(listOf(1, 3, 0))

    /** "Import config" refuses a configuration without these. */
    private val REQUIRED = listOf("containerVariant", "wineVersion", "dxwrapper", "dxwrapperConfig")

    /** Folders and files of the device the report came from. */
    private val FOREIGN = setOf("executablePath", "installPath", "drives")

    /** How long the file stays in the file picker. */
    const val SHOWN_MS = 24 * 60 * 60 * 1000L

    private val json = Json { prettyPrint = true }

    fun supportsConfig(versionName: String?): Boolean = SemVer.parse(versionName)?.let { it >= MIN_VERSION } == true

    /** True when GameNative would take [configJson]. */
    fun complete(configJson: String): Boolean = root(configJson) != null

    /**
     * What goes in the file, or null when GameNative would refuse it. [program] is the game's only
     * program, by its path inside the game's folder: GameNative doesn't choose by itself when there is
     * a crash reporter next to it.
     */
    fun build(configJson: String, program: String? = null): String? {
        val fields = root(configJson)?.filterKeys { it !in FOREIGN }?.toMutableMap() ?: return null
        // EmuReady writes this one for the launch intent, where GameNative adds the first name itself.
        val wrapper = fields.text("dxwrapperConfig").orEmpty()
        if ('=' !in wrapper.substringBefore(',')) fields["dxwrapperConfig"] = JsonPrimitive("version=$wrapper")
        if (program != null) fields["executablePath"] = JsonPrimitive(program)
        return json.encodeToString(JsonObject.serializer(), JsonObject(fields))
    }

    /** Name of the file, as the person looks for it in the file picker. */
    fun fileName(game: String): String =
        game.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), " ").replace(Regex("\\s+"), " ").trim(' ', '.').take(60).trim().ifEmpty { "GameNative" } + ".json"

    fun folder(filesDir: File) = File(filesDir, "gamenative-config")

    /** The file on offer, one at a time. */
    fun offered(filesDir: File, now: Long = System.currentTimeMillis()): List<File> =
        folder(filesDir).listFiles { file -> file.isFile && now - file.lastModified() < SHOWN_MS }.orEmpty().toList()

    /** Null = ready. [versionName] null = not installed. */
    fun block(inLibrary: Boolean, installed: Boolean, versionName: String?, registered: Boolean): ConfigLaunchBlock? = when {
        !inLibrary -> ConfigLaunchBlock.NOT_IN_LIBRARY
        !installed -> ConfigLaunchBlock.NOT_INSTALLED
        !supportsConfig(versionName) -> ConfigLaunchBlock.UNSUPPORTED_VERSION
        !registered -> ConfigLaunchBlock.NOT_REGISTERED
        else -> null
    }

    private fun root(configJson: String): JsonObject? =
        runCatching { Json.parseToJsonElement(configJson) as? JsonObject }.getOrNull()
            ?.takeIf { root -> REQUIRED.all { !root.text(it).isNullOrBlank() } }

    private fun Map<String, kotlinx.serialization.json.JsonElement>.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
