package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.GameFolders
import com.tachibanalabs.accela.data.GameLibraryScanner
import com.tachibanalabs.accela.util.StoragePaths
import com.tachibanalabs.accela.util.StorageVolumes
import android.content.Context
import com.tachibanalabs.accela.bridge.EngineGoldbergBridge
import com.tachibanalabs.accela.data.CompatibilityProbe
import com.tachibanalabs.accela.data.UnfinishedDownload
import android.content.Intent
import android.net.Uri
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.ports.AndroidCopy
import com.tachibanalabs.accela.ui.stage.PalcoBridge
import com.tachibanalabs.accela.ui.stage.PalcoGameVersion
import com.tachibanalabs.accela.ui.stage.PalcoLibraryFocus
import com.tachibanalabs.accela.ui.stage.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Models
// ---------------------------------------------------------------------------------------------

/** A game installed in the configured destination folder (default `<primário>/Games/ACCELA`) as the Biblioteca renders it. */
data class LibraryGameUi(
    val id: String,
    val name: String,
    val appId: String? = null,
    val path: String,
    val sizeBytes: Long = 0L,
    val headerUrl: String? = null,
    val goldberg: Boolean = false,
    val steamless: Boolean = false,
    val ready: Boolean = true,
    val installedAtMillis: Long = 0L,
    val depots: List<String> = emptyList(),
    val manifests: List<String> = emptyList(),
    val buildId: String? = null,
    val hasMeta: Boolean = false,
    /** The folder has a file the compatibility fix can swap. */
    val fixable: Boolean = true,
    /** The original files are kept, so the fix can be undone. */
    val fixReversible: Boolean = false,
    /** The job writing this folder right now, if any. */
    val download: LibraryDownload? = null,
    /** Left behind by a download that never ended (the app was closed, the battery died). */
    val unfinished: Boolean = false,
    val system: GameSystem = GameSystem.WINDOWS,
    /** Opened by an Android version, not by a PC game app. */
    val forAndroid: Boolean = false,
    /** Where that Android version stands; null for a PC game. */
    val android: AndroidCopy? = null,
) {
    /** The files are all there and nothing is changing them: only then the folder is a game. */
    val settled: Boolean get() = download == null && !unfinished

    /** Compatibility is missing and this game has something to fix. */
    val needsFix: Boolean get() = settled && !goldberg && fixable

    /** [name] as the search and the A–Z sort compare it. */
    internal val nameKey: String by lazy(LazyThreadSafetyMode.PUBLICATION) { searchKey(name) }

    val sizeLabel: String get() = if (sizeBytes > 0L) formatBytes(sizeBytes) else tr("size n/a", "tamanho n/d")

    val installedAtLabel: String?
        get() = if (installedAtMillis > 0L) {
            val pt = AppText.language == AppLanguage.PT_BR
            val pattern = if (pt) "dd/MM/yyyy HH:mm" else "MM/dd/yyyy HH:mm"
            val locale = if (pt) Locale.forLanguageTag("pt-BR") else Locale.US
            SimpleDateFormat(pattern, locale).format(Date(installedAtMillis))
        } else {
            null
        }
}

enum class LibraryFilter {
    ALL,
    READY,
    NO_GOLDBERG,
    ;

    val label: String
        get() = when (this) {
            ALL -> tr("All", "Todos")
            READY -> tr("Ready", "Prontos")
            NO_GOLDBERG -> tr("No compatibility", "Sem compatibilidade")
        }
}

/** What the games open in. */
enum class LibraryPlatform {
    ALL,
    PC,
    ANDROID,
    ;

    val label: String
        get() = when (this) {
            ALL -> tr("All", "Todos")
            PC -> "PC"
            ANDROID -> "Android"
        }
}

/** What the Library itself is doing to a game's folder. */
enum class LibraryWork { APPLYING_FIX, REMOVING_FIX, DELETING }

/**
 * Status of a library game, shared by its card and its detail page. `ready` only means the folder has files, so a game without
 * compatibility has to warn before it can say it is ready. A game with nothing to fix has nothing to warn about.
 */
internal enum class LibraryStatus {
    APPLYING,
    REMOVING,
    DELETING,
    DOWNLOADING,
    UPDATING,
    PREPARING,
    CLEANING,
    INCOMPLETE,
    NO_COMPATIBILITY,

    /** The files are here and the Android version that opens them isn't, or not as it should. */
    APP_MISSING,
    READY,
    NOT_READY,
    ;

    /** Something is happening in the folder, so the game can't be opened. */
    val working: Boolean
        get() = when (this) {
            APPLYING, REMOVING, DELETING, DOWNLOADING, UPDATING, PREPARING, CLEANING -> true
            INCOMPLETE, NO_COMPATIBILITY, APP_MISSING, READY, NOT_READY -> false
        }

    val label: String
        get() = when (this) {
            APPLYING -> tr("Applying…", "Aplicando…")
            REMOVING -> tr("Removing…", "Removendo…")
            DELETING -> tr("Deleting…", "Excluindo…")
            DOWNLOADING -> tr("Downloading…", "Baixando…")
            UPDATING -> tr("Updating…", "Atualizando…")
            PREPARING -> tr("Preparing…", "Preparando…")
            CLEANING -> tr("Cleaning up…", "Limpando…")
            INCOMPLETE -> tr("Incomplete", "Incompleto")
            NO_COMPATIBILITY -> tr("No compatibility", "Sem compatibilidade")
            APP_MISSING -> tr("One step left", "Falta um passo")
            READY -> tr("Ready", "Pronto")
            NOT_READY -> tr("Not ready yet", "Ainda não está pronto")
        }

    /** The detail page has room to spell out what the game is ready for; the rest matches the card. */
    val detailLabel: String
        get() = when (this) {
            READY -> tr("Ready to play", "Pronto para jogar")
            INCOMPLETE -> tr("Incomplete download", "Download incompleto")
            else -> label
        }

    /** [label] with how far [game]'s download is: "Downloading… 42%". */
    fun labelFor(game: LibraryGameUi): String {
        val percent = game.download?.percent?.takeIf { this == DOWNLOADING || this == UPDATING } ?: return label
        return "$label $percent%"
    }

    companion object {
        fun of(game: LibraryGameUi, work: LibraryWork?): LibraryStatus = when {
            work == LibraryWork.APPLYING_FIX -> APPLYING
            work == LibraryWork.REMOVING_FIX -> REMOVING
            work == LibraryWork.DELETING -> DELETING
            game.download != null -> when (game.download.stage) {
                LibraryDownload.Stage.CLEANING -> CLEANING
                LibraryDownload.Stage.PREPARING -> PREPARING
                LibraryDownload.Stage.DOWNLOADING -> if (game.download.isUpdate && !game.download.dlcOnly) UPDATING else DOWNLOADING
            }
            game.unfinished -> INCOMPLETE
            game.android == AndroidCopy.WORKING -> PREPARING
            game.android == AndroidCopy.UNFINISHED -> APP_MISSING
            game.needsFix -> NO_COMPATIBILITY
            game.ready -> READY
            else -> NOT_READY
        }
    }
}

enum class LibrarySort {
    RECENT,
    NAME,
    SIZE,
    ;

    val label: String
        get() = when (this) {
            RECENT -> tr("Recent", "Recentes")
            NAME -> "A–Z"
            SIZE -> tr("Size", "Tamanho")
        }
}

data class LibraryScanResult(
    val root: String,
    val games: List<LibraryGameUi> = emptyList(),
    val accessible: Boolean = true,
    val error: String? = null,
    val cardMissing: Boolean = false,
)

sealed interface LibraryOpResult {
    data class Ok(val message: String) : LibraryOpResult
    data class Failed(val message: String) : LibraryOpResult
}

sealed interface LibraryEvent {
    data class Message(val text: String) : LibraryEvent

    /** The game at [path] was deleted: whatever else shows it has to let go, and "In library" re-syncs. */
    data class Deleted(val path: String) : LibraryEvent
}

/** Goldberg apply/remove hook — the real engine bridge plugs in here (default: not connected). */
interface GoldbergBridge {
    suspend fun apply(game: LibraryGameUi): LibraryOpResult
    suspend fun remove(game: LibraryGameUi): LibraryOpResult
}

class UnavailableGoldbergBridge(
    private val reason: String = tr(
        "The engine is not part of this build.",
        "O motor não faz parte deste build.",
    ),
) : GoldbergBridge {
    override suspend fun apply(game: LibraryGameUi): LibraryOpResult = LibraryOpResult.Failed(reason)
    override suspend fun remove(game: LibraryGameUi): LibraryOpResult = LibraryOpResult.Failed(reason)
}

/**
 * Everything the Biblioteca needs from the platform/data layer. `AndroidLibraryDataSource`
 * implements it over the configured destination root (default `<primário>/Games/ACCELA`) + the Android intents; `DemoLibraryDataSource` is the
 * rich mockup fixture used by previews and design review. When api-data's `GameLibraryScanner`
 * lands, it can replace the internals of `AndroidLibraryDataSource` without touching the screen.
 * Opening a game is not here: `RunnerCoordinator` does it for the whole app.
 */
interface LibraryDataSource {
    suspend fun scan(root: String): LibraryScanResult
    fun openFolder(game: LibraryGameUi): Boolean
    fun shareText(text: String): Boolean
    fun openAppSettings(): Boolean
    suspend fun applyGoldberg(game: LibraryGameUi): LibraryOpResult
    suspend fun removeGoldberg(game: LibraryGameUi): LibraryOpResult
    suspend fun deleteGame(game: LibraryGameUi): LibraryOpResult
}

// ---------------------------------------------------------------------------------------------
// Real device data source: configured destination root + meta.json + Goldberg detection
// ---------------------------------------------------------------------------------------------

class AndroidLibraryDataSource(
    private val context: Context,
    private val goldbergBridge: GoldbergBridge = EngineGoldbergBridge(context),
) : LibraryDataSource {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun scan(root: String): LibraryScanResult = withContext(Dispatchers.IO) {
        val rootDir = File(root)
        // A folder that doesn't exist yet is an empty Library; a card that isn't there is not.
        if (StoragePaths.isVolumeMissing(root)) {
            return@withContext LibraryScanResult(root = root, games = emptyList(), cardMissing = true)
        }
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return@withContext LibraryScanResult(root = root, games = emptyList(), accessible = true, error = null)
        }
        if (!rootDir.canRead()) {
            return@withContext LibraryScanResult(
                root = root,
                games = emptyList(),
                accessible = false,
                error = tr("No read permission for $root", "Sem permissão de leitura em $root"),
            )
        }
        val games = mutableListOf<LibraryGameUi>()
        val children = runCatching { rootDir.listFiles() }.getOrNull().orEmpty()
        for (dir in children) {
            if (!GameFolders.isGame(dir, rootDir)) continue
            runCatching { readGame(dir, rootDir) }.getOrNull()?.let { games += it }
        }
        LibraryScanResult(
            root = root,
            games = games.sortedBy { it.name.lowercase(Locale.ROOT) },
            accessible = true,
        )
    }

    private fun readGame(dir: File, rootDir: File): LibraryGameUi? {
        val metaFile = File(dir, ".accela/meta.json")
        val meta: JsonObject? = if (metaFile.isFile) {
            runCatching { json.parseToJsonElement(metaFile.readText()).jsonObject }.getOrNull()
        } else {
            null
        }
        val name = meta?.str("name", "game_name", "title")?.takeIf { it.isNotBlank() } ?: dir.name
        val appId = meta?.str("appid", "app_id", "appId", "game_id")
            ?: readMarkerAppId(dir, rootDir)
            ?: readSteamAppId(dir)
        val headerUrl = meta?.str("header_url", "headerUrl", "header")
            ?: appId?.takeIf { it.isNotBlank() }?.let { "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$it/header.jpg" }
        val compatibility = CompatibilityProbe.of(dir)
        val system = GameSystem.of(meta?.str("system")) ?: GameSystem.WINDOWS
        val steamless = meta?.bool("steamless", "steamless_applied")
            ?: runCatching { dir.walkTopDown().any { it.isFile && it.name.endsWith(".steamless") } }.getOrDefault(false)
        val metaSize = meta?.long("size", "size_bytes", "sizeBytes") ?: 0L
        // What is on disk, like Home and the Companion count it; the saved size is only a fallback.
        val unfinished = UnfinishedDownload.isUnfinished(dir)
        val onDisk = runCatching { if (unfinished) GameLibraryScanner.writtenSize(dir) else GameLibraryScanner.computeSize(dir) }.getOrDefault(0L)
        val size = onDisk.takeIf { it > 0L } ?: metaSize
        val dateMs = meta?.long("installed_at_millis", "installedAtMillis")
            ?: runCatching {
                val raw = meta?.str("installed_at", "date", "installedAt")
                if (!raw.isNullOrBlank()) SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).parse(raw)?.time else null
            }.getOrNull()
            ?: dir.lastModified()
        val depots = meta?.arr("depots")?.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull
                is JsonObject -> el.str("id", "depot_id", "depotId")
                else -> null
            }
        }.orEmpty()
        val manifests = meta?.arr("manifests")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        val buildId = meta?.str("buildid", "build_id", "buildId")
        val ready = !unfinished && runCatching { dir.listFiles()?.any { it.name != ".accela" } == true }.getOrDefault(true)
        return LibraryGameUi(
            id = dir.absolutePath,
            name = name,
            appId = appId,
            path = dir.absolutePath,
            sizeBytes = size,
            headerUrl = headerUrl,
            goldberg = compatibility.applied,
            // Only the PC copy goes through a PC game app.
            fixable = compatibility.fixable && system == GameSystem.WINDOWS,
            fixReversible = compatibility.reversible,
            steamless = steamless,
            ready = ready,
            unfinished = unfinished,
            installedAtMillis = dateMs,
            depots = depots,
            manifests = manifests,
            buildId = buildId,
            hasMeta = meta != null,
            system = system,
            forAndroid = system != GameSystem.WINDOWS || !meta?.str("port").isNullOrBlank(),
        )
    }

    /** `<jogo>.pcgame` / `<jogo>.steam` marker files next to the folder (or inside it). */
    private fun readMarkerAppId(dir: File, rootDir: File): String? {
        val candidates = listOf(
            File(rootDir, "${dir.name}.pcgame"),
            File(rootDir, "${dir.name}.steam"),
            File(dir, "${dir.name}.pcgame"),
            File(dir, "${dir.name}.steam"),
        )
        for (c in candidates) {
            if (c.isFile) {
                val txt = runCatching { c.readText().trim() }.getOrDefault("")
                val digits = Regex("\\d{2,}").find(txt)?.value ?: txt.takeIf { it.all(Char::isDigit) && it.isNotBlank() }
                if (!digits.isNullOrBlank()) return digits
            }
        }
        return null
    }

    private fun readSteamAppId(dir: File): String? {
        val f = File(dir, "steam_appid.txt")
        if (!f.isFile) return null
        return runCatching { f.readText().trim().takeIf { it.all(Char::isDigit) && it.isNotBlank() } }.getOrNull()
    }

    override fun openFolder(game: LibraryGameUi): Boolean {
        // DocumentsUI on the volume of the game, scoped to its folder (no FileProvider needed).
        val uri = StorageVolumes.folderUri(game.path) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "vnd.android.document/directory")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    override fun shareText(text: String): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, tr("Share path", "Compartilhar caminho")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    override fun openAppSettings(): Boolean {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    override suspend fun applyGoldberg(game: LibraryGameUi): LibraryOpResult = goldbergBridge.apply(game)

    override suspend fun removeGoldberg(game: LibraryGameUi): LibraryOpResult = goldbergBridge.remove(game)

    override suspend fun deleteGame(game: LibraryGameUi): LibraryOpResult = withContext(Dispatchers.IO) {
        val dir = File(game.path)
        if (StoragePaths.isVolumeMissing(game.path)) {
            return@withContext LibraryOpResult.Failed(
                tr("The SD card isn't in the device; nothing was deleted.", "O cartão SD não está no aparelho; nada foi apagado."),
            )
        }
        if (!dir.exists()) {
            return@withContext LibraryOpResult.Ok(tr("${game.name} was no longer at ${game.path}.", "${game.name} já não existia em ${game.path}."))
        }
        if (!dir.isDirectory) {
            return@withContext LibraryOpResult.Failed(
                tr("The path of ${game.name} is not a folder; nothing was deleted.", "O caminho de ${game.name} não é uma pasta; nada foi apagado."),
            )
        }
        val ok = runCatching { dir.deleteRecursively() }.getOrDefault(false)
        if (ok) {
            LibraryOpResult.Ok(tr("${game.name} deleted.", "${game.name} excluído."))
        } else {
            LibraryOpResult.Failed(
                tr(
                    "Could not delete ${game.name}. Check storage permissions.",
                    "Não foi possível excluir ${game.name}. Verifique as permissões de armazenamento.",
                ),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Demo data source — mirrors mockups 06 (portrait) and 11 (landscape: 6 games, 3×2 grid)
// ---------------------------------------------------------------------------------------------

class DemoLibraryDataSource : LibraryDataSource {
    private val GB = 1024L * 1024L * 1024L
    private val locked = mutableSetOf<String>()
    private val games = mutableListOf(
        LibraryGameUi(
            id = "${StoragePaths.defaultDestination()}/Fear & Hunger",
            name = "Fear & Hunger",
            appId = "1002300",
            path = "${StoragePaths.defaultDestination()}/Fear & Hunger",
            sizeBytes = (0.95 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
            goldberg = true,
            steamless = true,
            ready = true,
            installedAtMillis = 1_797_452_000_000L,
            depots = listOf("1002301"),
            manifests = listOf("5893120741123456789"),
            buildId = "5893120741123456789",
            hasMeta = true,
        ),
        LibraryGameUi(
            id = "${StoragePaths.defaultDestination()}/VHOLUME",
            name = "VHOLUME",
            appId = "4131730",
            path = "${StoragePaths.defaultDestination()}/VHOLUME",
            sizeBytes = (6.1 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/4131730/header.jpg",
            goldberg = true,
            steamless = false,
            ready = true,
            installedAtMillis = 1_797_440_000_000L,
            depots = listOf("4131731"),
            manifests = listOf("7781001234567890123"),
            hasMeta = true,
        ),
        LibraryGameUi(
            id = "${StoragePaths.defaultDestination()}/Dread Hungers",
            name = "Dread Hungers",
            appId = "1992070",
            path = "${StoragePaths.defaultDestination()}/Dread Hungers",
            sizeBytes = (1.2 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1992070/header.jpg",
            goldberg = false,
            steamless = false,
            ready = true,
            installedAtMillis = 1_797_400_000_000L,
            hasMeta = true,
        ),
        LibraryGameUi(
            id = "${StoragePaths.defaultDestination()}/Signalis",
            name = "Signalis",
            appId = "1262350",
            path = "${StoragePaths.defaultDestination()}/Signalis",
            sizeBytes = (2.4 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1262350/header.jpg",
            goldberg = true,
            steamless = true,
            ready = true,
            installedAtMillis = 1_797_300_000_000L,
            hasMeta = true,
        ),
        LibraryGameUi(
            id = "${StoragePaths.defaultDestination()}/Crow Country",
            name = "Crow Country",
            appId = "1996010",
            path = "${StoragePaths.defaultDestination()}/Crow Country",
            sizeBytes = (1.8 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1996010/header.jpg",
            goldberg = true,
            steamless = false,
            ready = true,
            installedAtMillis = 1_797_200_000_000L,
            hasMeta = true,
        ),
        LibraryGameUi(
            id = "${StoragePaths.defaultDestination()}/Mouthwashing",
            name = "Mouthwashing",
            appId = "2475490",
            path = "${StoragePaths.defaultDestination()}/Mouthwashing",
            sizeBytes = (0.7 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/2475490/header.jpg",
            goldberg = false,
            steamless = false,
            ready = true,
            installedAtMillis = 1_797_100_000_000L,
            hasMeta = true,
        ),
    )

    override suspend fun scan(root: String): LibraryScanResult {
        delay(260)
        return LibraryScanResult(root = root, games = games.toList(), accessible = true)
    }

    override fun openFolder(game: LibraryGameUi): Boolean = true

    override fun shareText(text: String): Boolean = true

    override fun openAppSettings(): Boolean = true

    override suspend fun applyGoldberg(game: LibraryGameUi): LibraryOpResult {
        delay(700)
        if (game.name in locked) {
            return LibraryOpResult.Failed(com.tachibanalabs.accela.ui.state.EngineCopy.nothingExtra())
        }
        val idx = games.indexOfFirst { it.id == game.id }
        if (idx >= 0) games[idx] = games[idx].copy(goldberg = true, fixReversible = true)
        return LibraryOpResult.Ok(tr("Compatibility applied to ${game.name}.", "Compatibilidade aplicada em ${game.name}."))
    }

    override suspend fun removeGoldberg(game: LibraryGameUi): LibraryOpResult {
        delay(700)
        val idx = games.indexOfFirst { it.id == game.id }
        if (idx >= 0) games[idx] = games[idx].copy(goldberg = false, fixReversible = false)
        return LibraryOpResult.Ok(
            tr("Compatibility removed from ${game.name}. The original files are back.", "Compatibilidade removida de ${game.name}. Os arquivos originais voltaram."),
        )
    }

    override suspend fun deleteGame(game: LibraryGameUi): LibraryOpResult {
        delay(360)
        val removed = games.removeAll { it.id == game.id }
        return if (removed) {
            LibraryOpResult.Ok(tr("${game.name} deleted.", "${game.name} excluído."))
        } else {
            LibraryOpResult.Failed(tr("${game.name} was no longer in the library.", "${game.name} não estava mais na biblioteca."))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// UI state + controller
// ---------------------------------------------------------------------------------------------

private val CombiningMarks = Regex("\\p{M}+")

/** Lower case without accents: "Pokémon" is found by "pokemon". */
private fun searchKey(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
    .replace(CombiningMarks, "")
    .lowercase(Locale.ROOT)

data class LibraryUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val accessible: Boolean = true,
    val root: String = StoragePaths.defaultDestination(),
    val games: List<LibraryGameUi> = emptyList(),
    val query: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val platform: LibraryPlatform = LibraryPlatform.ALL,
    val sort: LibrarySort = LibrarySort.RECENT,
    val error: String? = null,
    /** The games folder is on a card that isn't in the device. */
    val cardMissing: Boolean = false,
    val busyGameId: String? = null,
    /** What is being done to [busyGameId]. */
    val work: LibraryWork? = null,
    val lastScanAtMillis: Long = 0L,
    /** The job writing a game folder; [withDownload] puts it on the games. */
    val download: LibraryDownload? = null,
) {
    /** Filtered and sorted once per state, however many times the screen asks. */
    val visibleGames: List<LibraryGameUi> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val q = searchKey(query.trim())
        val filtered = shelf.filter { game ->
            val matchesQuery = q.isEmpty() || game.nameKey.contains(q) || (game.appId?.contains(q) == true)
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.READY -> game.ready
                LibraryFilter.NO_GOLDBERG -> game.needsFix
            }
            matchesQuery && matchesFilter
        }
        when (sort) {
            // What is arriving now is as recent as it gets, whatever date its folder has.
            LibrarySort.RECENT -> filtered.sortedWith(compareByDescending<LibraryGameUi> { it.download != null }.thenByDescending { it.installedAtMillis })
            LibrarySort.NAME -> filtered.sortedBy { it.nameKey }
            LibrarySort.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    /** There are games of both kinds, so it is worth telling them apart. */
    val mixed: Boolean get() = games.any { it.forAndroid } && games.any { !it.forAndroid }

    /** The games of the chosen [platform]. */
    val shelf: List<LibraryGameUi>
        get() = when (platform) {
            LibraryPlatform.PC -> if (mixed) games.filter { !it.forAndroid } else games
            LibraryPlatform.ANDROID -> if (mixed) games.filter { it.forAndroid } else games
            LibraryPlatform.ALL -> games
        }

    /** Filters that leave something out and something in, and the one that is on. */
    val filters: List<LibraryFilter>
        get() {
            val fixes = games.count { it.needsFix }
            val ready = games.count { it.ready }
            return LibraryFilter.entries.filter {
                it == filter || when (it) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.READY -> ready in 1 until games.size
                    LibraryFilter.NO_GOLDBERG -> fixes > 0
                }
            }
        }

    /** "12 games · 48.2 GB". */
    val summary: String
        get() {
            val count = if (games.size == 1) tr("1 game", "1 jogo") else tr("${games.size} games", "${games.size} jogos")
            return if (totalBytes > 0L) "$count · ${formatBytes(totalBytes)}" else count
        }

    /** The work going on in [game]'s folder, if any. */
    fun workOn(game: LibraryGameUi): LibraryWork? = work?.takeIf { busyGameId == game.id }
    val totalBytes: Long get() = games.sumOf { it.sizeBytes }
    val isEmpty: Boolean get() = !loading && error == null && accessible && !cardMissing && games.isEmpty()
    val hasNoMatches: Boolean get() = !loading && error == null && games.isNotEmpty() && visibleGames.isEmpty()
}

/** Which copies open in an Android version, and where each of those stands. */
internal fun LibraryUiState.withAndroid(copies: Map<String, AndroidCopy>): LibraryUiState =
    if (copies.isEmpty()) this else copy(games = games.map { game -> copies[game.path]?.let { game.copy(forAndroid = true, android = it) } ?: game })

/**
 * State + actions for the Biblioteca. Scanning/actions run on IO; UI state is a [StateFlow];
 * one-shot messages are emitted on [events] for the route's snackbar.
 */
class LibraryController(
    private val source: LibraryDataSource,
    destinationRoot: String = StoragePaths.defaultDestination(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(LibraryUiState(root = destinationRoot))
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    private var loadJob: kotlinx.coroutines.Job? = null
    private var loaded = false
    private var rescanAfterWork = false
    private var downloadEnded = false

    fun load(force: Boolean = false) {
        if (loaded && !force) return
        loaded = true
        refresh()
    }

    /**
     * Reads the folder again. [quiet] is for the scans nobody asked for (coming back to the tab, a
     * card that left): the screen stays as it is until the answer arrives, and only what changed moves.
     */
    fun refresh(quiet: Boolean = false) {
        // A scan would read a folder halfway through a change; it runs when the change is done.
        if (_state.value.busyGameId != null) {
            rescanAfterWork = true
            return
        }
        loadJob?.cancel()
        _state.update {
            val bare = it.games.isEmpty() && it.download == null
            val first = bare && it.lastScanAtMillis == 0L
            // A scan already on screen stays on screen when a quiet one takes over.
            it.copy(loading = it.loading || first || (bare && !quiet), refreshing = it.refreshing || (!bare && !quiet))
        }
        loadJob = scope.launch {
            val root = _state.value.root
            val result = try {
                withContext(Dispatchers.IO) { source.scan(root) }
            } catch (c: CancellationException) {
                // A newer scan took over, or the Library moved to another folder. Not a failure.
                throw c
            } catch (_: Exception) {
                null
            }
            _state.update {
                val scanned = if (result == null) {
                    it.copy(error = tr("Couldn't read $root.", "Não foi possível ler $root."))
                } else {
                    it.copy(
                        accessible = result.accessible,
                        cardMissing = result.cardMissing,
                        root = result.root,
                        games = result.games,
                        error = result.error,
                        lastScanAtMillis = System.currentTimeMillis(),
                    )
                }
                scanned.copy(loading = false, refreshing = false, download = it.download.takeUnless { downloadEnded })
            }
            downloadEnded = false
            // The Companion keeps showing the game in focus: give it the fresh facts too
            // (an update changes the size and build of the folder).
            result?.games?.forEach(::refreshFocus)
        }
    }

    /**
     * The job writing a game folder, or null once it is over. The last scan was made halfway
     * through, so an ended download stays on its card until a new one has read the folder.
     */
    fun setDownload(download: LibraryDownload?) {
        val last = _state.value.download
        downloadEnded = download == null && last != null && loaded
        if (!downloadEnded) _state.update { it.copy(download = download) }
        if (loaded && last != null && last.path != download?.path) refresh(quiet = true)
    }

    fun setQuery(value: String) = _state.update { it.copy(query = value) }

    fun setFilter(value: LibraryFilter) = _state.update { it.copy(filter = value) }

    fun setPlatform(value: LibraryPlatform) = _state.update { it.copy(platform = value) }

    fun setSort(value: LibrarySort) = _state.update { it.copy(sort = value) }

    /** Focuses a game on the Companion (second screen shows cover/name/badges). */
    fun focus(game: LibraryGameUi?) {
        PalcoBridge.focusGame(
            game?.let {
                PalcoLibraryFocus(
                    gameName = it.name,
                    appId = it.appId,
                    sizeBytes = it.sizeBytes,
                    headerUrl = it.headerUrl,
                    goldberg = it.goldberg,
                    steamless = it.steamless,
                    ready = it.ready,
                    path = it.path,
                    busy = it.id == _state.value.busyGameId,
                    // Steam's side and the update state are added live by `withVersion`.
                    version = PalcoGameVersion(installedBuild = it.buildId, path = it.path),
                    forAndroid = it.forAndroid,
                )
            },
        )
    }

    /** Publishes [game] again if it is the one in focus; never steals or restores a focus. */
    private fun refreshFocus(game: LibraryGameUi) {
        if (PalcoBridge.libraryFocus.value?.path == game.path) focus(game)
    }

    fun clearFocus() = PalcoBridge.clearGameFocus()

    fun openFolder(game: LibraryGameUi): Boolean = source.openFolder(game)

    fun shareGame(game: LibraryGameUi): Boolean = source.shareText("${game.name} — ${game.path}")

    fun openAppSettings(): Boolean = source.openAppSettings()

    /** Applies or removes the compatibility fix; the card answers at once and a rescan confirms it. */
    internal fun changeFix(game: LibraryGameUi, fix: CompatibilityFix) {
        val apply = fix == CompatibilityFix.APPLY
        work(game, if (apply) LibraryWork.APPLYING_FIX else LibraryWork.REMOVING_FIX) {
            val result = if (apply) source.applyGoldberg(game) else source.removeGoldberg(game)
            if (result is LibraryOpResult.Ok) {
                val changed = game.copy(goldberg = apply, fixReversible = apply)
                _state.update { current -> current.copy(games = current.games.map { if (it.id == game.id) changed else it }) }
            }
            // Whatever it says, the folder decides: a failure may have changed part of it.
            rescanAfterWork = true
            result
        }
    }

    fun deleteGame(game: LibraryGameUi) = work(game, LibraryWork.DELETING) {
        val result = source.deleteGame(game)
        if (result is LibraryOpResult.Ok) {
            if (PalcoBridge.libraryFocus.value?.path == game.path) clearFocus()
            _state.update { current -> current.copy(games = current.games.filterNot { it.id == game.id }) }
            _events.emit(LibraryEvent.Deleted(game.path))
        }
        result
    }

    /** One change at a time, with no scan running over it. */
    private fun work(game: LibraryGameUi, kind: LibraryWork, block: suspend () -> LibraryOpResult) {
        if (_state.value.busyGameId != null) return
        if (loadJob?.isActive == true) {
            loadJob?.cancel()
            rescanAfterWork = true
        }
        _state.update { it.copy(busyGameId = game.id, work = kind, loading = false, refreshing = false) }
        refreshFocus(game)
        scope.launch {
            val result = block()
            _state.update { it.copy(busyGameId = null, work = null) }
            _state.value.games.firstOrNull { it.id == game.id }?.let(::refreshFocus)
            _events.emit(
                LibraryEvent.Message(
                    when (result) {
                        is LibraryOpResult.Ok -> result.message
                        is LibraryOpResult.Failed -> result.message
                    },
                ),
            )
            if (rescanAfterWork) {
                rescanAfterWork = false
                refresh()
            }
        }
    }

    fun release() {
        loadJob?.cancel()
        clearFocus()
        runCatching { scope.cancel() }
    }
}

// ---------------------------------------------------------------------------------------------
// meta.json helpers (tolerant, like the rest of ACCELA)
// ---------------------------------------------------------------------------------------------

private fun JsonObject.str(vararg keys: String): String? {
    for (k in keys) {
        val v = this[k] as? JsonPrimitive ?: continue
        v.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return null
}

private fun JsonObject.long(vararg keys: String): Long? {
    for (k in keys) {
        val v = this[k] as? JsonPrimitive ?: continue
        v.contentOrNull?.toLongOrNull()?.let { return it }
    }
    return null
}

private fun JsonObject.bool(vararg keys: String): Boolean? {
    for (k in keys) {
        val v = this[k] as? JsonPrimitive ?: continue
        v.booleanOrNull?.let { return it }
    }
    return null
}

private fun JsonObject.arr(vararg keys: String): List<kotlinx.serialization.json.JsonElement>? {
    for (k in keys) {
        val v = this[k] as? JsonArray ?: continue
        return v
    }
    return null
}
