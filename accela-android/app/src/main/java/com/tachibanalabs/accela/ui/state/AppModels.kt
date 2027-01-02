package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.InstalledDlc
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.GameVersion
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.util.StoragePaths

import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.StageDisplayInfo
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.ThemeMode

// ---------------------------------------------------------------------------------------------
// Jobs / processing
// ---------------------------------------------------------------------------------------------

/** Phases of the ACCELA pipeline (DESIGN_SPEC §10.1.5 + §16.3). */
enum class JobPhase(
    private val labelEn: String,
    private val labelPt: String,
    private val shortEn: String,
    private val shortPt: String,
) {
    LENDO_ZIP("Reading zip", "Lendo zip", "Reading zip", "Lendo zip"),
    BAIXANDO("Downloading content", "Baixando conteúdo", "Downloading", "Baixando"),
    STEAMLESS("Preparation", "Preparação", "Preparation", "Preparação"),
    GOLDBERG("Compatibility", "Compatibilidade", "Compatibility", "Compatibilidade"),
    FINALIZANDO("Finishing", "Finalizando", "Finishing", "Finalizando"),
    CONCLUIDO("Done", "Concluído", "Ready", "Pronto"),
    FALHOU("Failed", "Falhou", "Failed", "Falhou"),
    ;

    /** Localized phase label (getter so it follows the current UI language). */
    val label: String get() = tr(labelEn, labelPt)

    /** Localized short label used by the stepper/pills. */
    val short: String get() = tr(shortEn, shortPt)

    /** The 4 steps shown in the Home stepper. */
    val stepIndex: Int
        get() = when (this) {
            LENDO_ZIP -> 0
            BAIXANDO -> 1
            STEAMLESS -> 2
            GOLDBERG -> 3
            FINALIZANDO -> 3
            CONCLUIDO -> 4
            FALHOU -> -1
        }

    companion object {
        val stepper = listOf(LENDO_ZIP, BAIXANDO, STEAMLESS, GOLDBERG)
    }
}

enum class JobStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

enum class JobSource { ZIP_PICKER, RECENT_ZIP, HUBCAP, INTENT }

/** Present on jobs that update an installed game in place. */
data class JobUpdate(
    val fromBuild: String?,
    val toBuild: String?,
    /** Every depot the zip offers, saved so later checks can tell a new depot from a skipped one. */
    val availableDepotIds: List<String> = emptyList(),
    /** Preparation the installed game already has: kept even if the setting is off. */
    val keepSteamless: Boolean = false,
    /** DLC being put into the game: what came of it is removed again when the job doesn't finish. */
    val addedDepotIds: Set<String> = emptySet(),
    /** DLC leaving the game at the end, once its own version of the files it had changed is back. */
    val removedDepotIds: Set<String> = emptySet(),
    /** The game itself stays on the build it is: this is only about its DLC. */
    val dlcOnly: Boolean = false,
)

/** The Android version a download is for: its files are what matters, not a game for a PC game app. */
data class JobPort(
    /** Its project, which is also how the catalogue names it. */
    val repo: String,
    val name: String,
    /** It only accepts the prepared .exe. */
    val clean: Boolean = false,
)

/** One item in the processing queue. While RUNNING, progress/speed/phase are live. */
data class QueueJob(
    val id: String,
    val fileName: String,
    val displayName: String,
    val appId: String? = null,
    val totalBytes: Long = 0L,
    val depotsTotal: Int = 0,
    val depotsDone: Int = 0,
    val phase: JobPhase = JobPhase.LENDO_ZIP,
    /** 0..1, or null when the current phase is indeterminate. */
    val progress: Float? = null,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBps: Long = 0L,
    val detail: String = "",
    val status: JobStatus = JobStatus.QUEUED,
    val source: JobSource = JobSource.ZIP_PICKER,
    /** Local path/content-URI of the Hubcap zip this job was created from (handed to the engine). */
    val zipPath: String? = null,
    /** Depots chosen in the selection screen (empty = engine default/all). */
    val selectedDepotIds: List<String> = emptyList(),
    /** Per-job destination override (from the depot selection screen); falls back to settings. */
    val destinationOverride: String? = null,
    /** The game folder this job is writing to, from the moment the engine takes it. */
    val folder: String? = null,
    /** [folder] didn't hold a game before this job. */
    val folderIsNew: Boolean = false,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val errorCode: String? = null,
    val destination: String? = null,
    val elapsedMs: Long = 0L,
    val goldbergApplied: Boolean = false,
    val steamlessApplied: Boolean = false,
    /** Non-null when this job updates a game that is already installed. */
    val update: JobUpdate? = null,
    /** Which of the game's copies to download. Only an Android version asks for another than Windows. */
    val system: GameSystem = GameSystem.WINDOWS,
    val port: JobPort? = null,
    /** DLC the person left out (Steam app IDs). Says nothing when [selectedDepotIds] already does. */
    val leftDlc: Set<String> = emptySet(),
) {
    val isActive: Boolean get() = status == JobStatus.RUNNING
    val isQueued: Boolean get() = status == JobStatus.QUEUED
    val isUpdate: Boolean get() = update != null

    /** DLC going into or out of an installed game, which is otherwise left as it is. */
    val isDlcOnly: Boolean get() = update?.dlcOnly == true

    /** What the person is told: an update is what changes the game's version, DLC is a download. */
    val readsAsUpdate: Boolean get() = isUpdate && !isDlcOnly

    /** DLC goes in or out: a job that stops puts the game back, and the folder is busy until then. */
    val changesDlc: Boolean get() = update?.let { it.addedDepotIds.isNotEmpty() || it.removedDepotIds.isNotEmpty() } == true

    /** This job wrote (or was going to write) the game folder at [path]. */
    fun isAbout(path: String): Boolean {
        val wanted = StoragePaths.resolvePrimaryAlias(path)
        return listOfNotNull(destination, folder, destinationOverride).any { StoragePaths.resolvePrimaryAlias(it) == wanted }
    }

    /** "Updating Hollow Knight" while an update waits/runs; otherwise just the game name. */
    val titleLabel: String
        get() {
            val name = displayName.ifBlank { fileName }
            return if (readsAsUpdate && (isActive || isQueued)) tr("Updating $name", "Atualizando $name") else name
        }

    /** "Build 21000000 → 22529139" for updates (null for new downloads). */
    val updateLabel: String?
        get() = update?.let { u ->
            when {
                u.dlcOnly -> if (u.addedDepotIds.isEmpty()) tr("Removing DLC", "Removendo DLC") else tr("Adding DLC", "Adicionando DLC")
                u.toBuild == null -> tr("Update", "Atualização")
                u.fromBuild == null || u.fromBuild == u.toBuild -> "Build ${u.toBuild}"
                else -> "Build ${u.fromBuild} → ${u.toBuild}"
            }
        }

    /** Headline for a finished job: "Updated to build 22529139" / "Ready to play". */
    val doneLabel: String
        get() = when {
            update == null -> tr("Ready to play", "Pronto para jogar")
            update.dlcOnly -> if (update.addedDepotIds.isEmpty()) tr("DLC removed", "DLC removida") else tr("DLC added", "DLC adicionada")
            update.toBuild == null -> tr("Updated", "Atualizado")
            else -> tr("Updated to build ${update.toBuild}", "Atualizado para o build ${update.toBuild}")
        }
}

enum class HomeMode { IDLE, PROCESSING, SUCCESS, ERROR }

// ---------------------------------------------------------------------------------------------
// Logs
// ---------------------------------------------------------------------------------------------

enum class LogLevel(val tag: String) {
    DEBUG("DEBUG"),
    INFO("INFO"),
    OK("OK"),
    WARN("WARN"),
    ERROR("ERROR"),
    RAW("RAW"),
}

data class LogLine(
    val id: Long,
    val time: String,
    val module: String,
    val level: LogLevel,
    val message: String,
)

// ---------------------------------------------------------------------------------------------
// Hubcap (Fetch Manifest)
// ---------------------------------------------------------------------------------------------

enum class HubcapStatus { UNKNOWN, CHECKING, ONLINE, OFFLINE, NO_KEY, KEY_REFUSED, CLOUDFLARE }

/** States in which Hubcap can't be used until something changes. */
private val HubcapTrouble = setOf(HubcapStatus.OFFLINE, HubcapStatus.KEY_REFUSED, HubcapStatus.CLOUDFLARE)

enum class HubcapErrorKind {
    NONE,
    MISSING_KEY,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    RATE_LIMITED,
    SERVER,
    NETWORK,
    CLOUDFLARE,
    ;

    /**
     * What a failed account check says about the connection. The site answering is not the same as
     * being connected: a refused key used to show as "Online" in Settings while nothing worked.
     */
    val accountStatus: HubcapStatus
        get() = when (this) {
            UNAUTHORIZED, FORBIDDEN -> HubcapStatus.KEY_REFUSED
            MISSING_KEY -> HubcapStatus.NO_KEY
            CLOUDFLARE -> HubcapStatus.CLOUDFLARE
            RATE_LIMITED -> HubcapStatus.ONLINE
            NETWORK, SERVER, NOT_FOUND -> HubcapStatus.OFFLINE
            NONE -> HubcapStatus.UNKNOWN
        }
}

enum class SearchSort(private val labelEn: String, private val labelPt: String) {
    RELEVANCE("Relevance", "Relevância"),
    ALPHABETICAL("A–Z", "A–Z"),
    ;

    /** Localized sort label shown in the segmented control. */
    val label: String get() = tr(labelEn, labelPt)
}

enum class SearchState { IDLE, LOADING, SUCCESS, ERROR }

enum class TestState { IDLE, TESTING, OK, ERROR }

/** Health + `/user/stats` snapshot shown in the Hubcap rail and Ajustes. */
data class HubcapAccount(
    val status: HubcapStatus = HubcapStatus.UNKNOWN,
    val username: String? = null,
    val dailyUsage: Int = 0,
    val dailyLimit: Int = 0,
    val totalCalls: Int = 0,
    val expiresAt: String? = null,
    val canMakeRequests: Boolean = true,
    val lastCheck: String? = null,
    /** Why the last check failed; null once one works. */
    val failure: HubcapFailure? = null,
) {
    val errorKind: HubcapErrorKind get() = failure?.kind ?: HubcapErrorKind.NONE
    val hasStats: Boolean get() = username != null || dailyLimit > 0
}

/** A game row returned by the Hubcap search (already filtered/ranked by ACCELA). */
data class HubcapResult(
    val appId: String,
    val name: String,
    /** Real game size from Steam ("≈ 4.9 GB"); blank while unknown. Never the zip size. */
    val sizeLabel: String,
    val headerUrl: String,
    val manifestAvailable: Boolean = true,
    val downloaded: Boolean = false,
    val downloadingFraction: Float? = null,
    /** Current public build on Steam and its date (epoch seconds), when known. */
    val buildId: String? = null,
    val buildDateSec: Long? = null,
) {
    /** Fills size/build from Steam's public info; keeps what it had when [info] is unknown. */
    fun withSteam(info: SteamAppInfo?): HubcapResult = if (info == null) this else copy(
        sizeLabel = info.size?.let { approxSize(it.diskBytes) } ?: sizeLabel,
        buildId = info.buildId ?: buildId,
        buildDateSec = info.buildDateSec ?: buildDateSec,
    )
}

/** Typed failure surfaced by the Hubcap backend (mapped from HubcapException). */
data class HubcapFailure(
    val kind: HubcapErrorKind,
    private val titlePhrase: Phrase,
    private val bodyPhrase: Phrase,
    val technical: String? = null,
) {
    /** In the current language, even when the failure is older than the choice of language. */
    val title: String get() = titlePhrase.text
    val body: String get() = bodyPhrase.text

    /** Title and body in one line, for a banner. */
    val sentence: Phrase get() = Phrase("${titlePhrase.en}. ${bodyPhrase.en}", "${titlePhrase.pt}. ${bodyPhrase.pt}")

    companion object {
        /** No answer at all. [cause] is only for the log. */
        fun offline(cause: String? = null) = HubcapFailure(
            HubcapErrorKind.NETWORK,
            Phrase("No connection to Hubcap", "Sem conexão com o Hubcap"),
            Phrase("Check your internet connection.", "Verifique sua internet."),
            cause,
        )
    }
}

data class HubcapUiState(
    val query: String = "",
    val recentQueries: List<String> = emptyList(),
    val sort: SearchSort = SearchSort.RELEVANCE,
    val includeHidden: Boolean = false,
    val results: List<HubcapResult> = emptyList(),
    val totalCount: Int = 0,
    val rawTotal: Int = 0,
    val hiddenCount: Int = 0,
    val searchState: SearchState = SearchState.IDLE,
    val failure: HubcapFailure? = null,
    val downloadingAppId: String? = null,
    val downloadFraction: Float? = null,
    val downloadFailure: HubcapFailure? = null,
    /** Which game [downloadFailure] belongs to (the detail shows it inline on that game's CTA). */
    val downloadFailureAppId: String? = null,
    val cloudflareOpen: Boolean = false,
    val testState: TestState = TestState.IDLE,
    val testMessage: Phrase? = null,
    val account: HubcapAccount = HubcapAccount(),
    val lastSearchedQuery: String = "",
)

// ---------------------------------------------------------------------------------------------
// Settings, library, engine, device
// ---------------------------------------------------------------------------------------------

/** UI-facing settings model. Mirrors `data.AppSettings`; the data adapter maps 1:1. */
data class AppSettings(
    val hubcapApiKey: String = "",
    val destination: String = StoragePaths.defaultDestination(),
    val maxDownloads: Int = 16,
    val runSteamless: Boolean = true,
    val autoSkipSingleChoice: Boolean = true,
    /** Turns the Wi-Fi back on when something switches it off under a download with the screen off. */
    val keepWifi: Boolean = true,
    val themeMode: String = ThemeMode.ACCELA.storageValue,
    val accentColor: String = AccentPreset.ROSE_LAIN.hex,
    val pureBlack: Boolean = true,
    val gifEnabled: Boolean = true,
    val secondScreenEnabled: Boolean = false,
    val secondScreenMode: String = "AUTO",
    val showLogs: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val sonicUnlocked: Boolean = false,
    val gameNativeHintDismissed: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    /** Soft semantic haptics on every control (system settings still apply). Default ON. */
    val hapticsEnabled: Boolean = true,
    /** Frosted dock without live blur → opaque tonal surface. Default OFF (blur on). */
    val reduceDynamicBlur: Boolean = false,
    /** Community data from EmuReady; off = no request is made. Default ON. */
    val communityEnabled: Boolean = true,
    /** One discreet notification per new version. Default ON. */
    val notifyUpdates: Boolean = true,
) {
    val hasApiKey: Boolean get() = hubcapApiKey.isNotBlank()

    fun themeModeEnum(): ThemeMode = ThemeMode.fromStorage(themeMode)

    fun accentPreset(): AccentPreset =
        AccentPreset.entries.firstOrNull { it.hex.equals(accentColor, ignoreCase = true) || it.name.equals(accentColor, ignoreCase = true) }
            ?: AccentPreset.ROSE_LAIN

    /** "Restore default settings": preferences go back, what belongs to the user stays. */
    fun restoredDefaults(): AppSettings =
        AppSettings(hubcapApiKey = hubcapApiKey, recentSearches = recentSearches, sonicUnlocked = sonicUnlocked)

    /** Never leak the key through logs/toString. */
    fun maskedKey(): String {
        val k = hubcapApiKey
        if (k.isBlank()) return ""
        return if (k.length <= 8) "•".repeat(k.length) else "${k.take(4)}${"•".repeat(12)}${k.takeLast(4)}"
    }

    override fun toString(): String = "AppSettings(hubcapApiKey=${maskedKey()}, destination=$destination, maxDownloads=$maxDownloads, themeMode=$themeMode, ...)"
}

data class LibrarySummary(
    val count: Int = 0,
    val totalBytes: Long = 0L,
    val root: String = StoragePaths.defaultDestination(),
    val loading: Boolean = false,
    /** Steam AppIDs of the games the Library actually lists (meta.json / GameNative `.steam`). */
    val installedAppIds: Set<String> = emptySet(),
    /** [LibraryInstallIndex.nameKey] of every listed game folder/name (games without meta/AppID). */
    val installedNameKeys: Set<String> = emptySet(),
    /** What each listed game has installed (build, depots, GIDs): input of the update check. */
    val installed: List<InstalledGame> = emptyList(),
)

// ---------------------------------------------------------------------------------------------
// Versions / updates
// ---------------------------------------------------------------------------------------------

/** One Library game with what Steam says about it. */
data class GameUpdateRow(
    val game: InstalledGame,
    val version: GameVersion,
    /** The DLC there is for it. Empty also while Steam hasn't said. */
    val dlc: List<InstalledDlc> = emptyList(),
)

/** Hubcap fetch + verification running for one update, before its job is queued. */
data class UpdatePreparation(
    val path: String,
    val fraction: Float? = null,
    val verifying: Boolean = false,
    /** DLC files are being deleted: nothing to fetch, and no stopping halfway. */
    val removing: Boolean = false,
)

data class UpdateFailure(
    val title: String,
    val body: String,
    val kind: HubcapErrorKind = HubcapErrorKind.NONE,
    /** False when there is nothing left to try: it only says how it ended. */
    val canRetry: Boolean = true,
    /** The way out is updating the game. */
    val updateFirst: Boolean = false,
)

data class UpdatesUiState(
    /** Every Library game, updates first ([com.tachibanalabs.accela.data.GameUpdatePolicy.sorted]). */
    val rows: List<GameUpdateRow> = emptyList(),
    val checking: Boolean = false,
    /** The last check could not reach Steam; rows may show an older answer. */
    val checkFailed: Boolean = false,
    val lastCheckedAtMs: Long? = null,
    val preparing: UpdatePreparation? = null,
    /** Why the last "Update" tap did not start, by game path. */
    val failures: Map<String, UpdateFailure> = emptyMap(),
    /** Goes up when the files of a game changed without a job in the queue. */
    val changes: Int = 0,
) {
    val availableCount: Int get() = rows.count { it.version.available != null }

    /** Lookup by Library folder path. */
    fun version(path: String): GameVersion? = rows.firstOrNull { it.game.path == path }?.version

    /** The DLC worth showing: one with nothing in it only unlocks something. */
    fun dlc(path: String): List<InstalledDlc> = rows.firstOrNull { it.game.path == path }?.dlc.orEmpty().filter { it.sizeBytes != 0L }
}

/**
 * Single source of truth for Hubcap's "In library" / "Open library": a result is installed only
 * when the **Library scan** lists it (same [com.tachibanalabs.accela.data.GameLibraryScanner] the
 * Biblioteca uses) — matched by Steam AppID, or by folder/game name for pre-existing games without
 * `.accela/meta.json`. Saving the manifest zip, queueing or a failed/cancelled job never counts.
 */
object LibraryInstallIndex {

    /** Case/punctuation-insensitive key: "Fear & Hunger", "Fear_Hunger" and "FEAR HUNGER" match. */
    fun nameKey(raw: String?): String =
        raw.orEmpty().lowercase().filter { it.isLetterOrDigit() }

    fun isInstalled(appId: String?, name: String?, library: LibrarySummary): Boolean {
        val id = appId?.trim().orEmpty()
        if (id.isNotEmpty() && id in library.installedAppIds) return true
        val key = nameKey(name)
        return key.isNotEmpty() && key in library.installedNameKeys
    }

    /** Re-derives `downloaded` for every result from [library] (true only when installed). */
    fun mark(results: List<HubcapResult>, library: LibrarySummary): List<HubcapResult> =
        results.map { r ->
            val installed = isInstalled(r.appId, r.name, library)
            if (r.downloaded == installed) r else r.copy(downloaded = installed)
        }
}

data class EngineInfo(
    val label: String = tr("Checking engine…", "Verificando motor…"),
    val tone: StatusTone = StatusTone.NEUTRAL,
    val lines: List<String> = listOf(
        tr("The embedded engine is starting", "O motor embutido está iniciando"),
        tr("The first start sets it up and takes longer", "O primeiro uso faz a instalação e demora mais"),
    ),
    val available: Boolean = false,
)

data class PermissionState(
    val storage: Boolean = false,
    val allFiles: Boolean = false,
    val notifications: Boolean = false,
    val targetSdk: Int = 28,
)

/** A .zip already sitting in Downloads (MediaStore/File scan). */
data class RecentZip(
    val name: String,
    val sizeBytes: Long,
    val path: String,
    val lastModified: Long,
)

/** Where the games go, as last seen. The space of this volume is in [AppUiState]. */
data class DestinationState(
    /** "Internal storage", "SanDisk SD card"… Null while unknown or when it isn't there. */
    val label: String? = null,
    val removable: Boolean = false,
    /** The saved folder is on a card that isn't in the device. */
    val missing: Boolean = false,
)

// ---------------------------------------------------------------------------------------------
// Whole-app state
// ---------------------------------------------------------------------------------------------

data class AppUiState(
    val ready: Boolean = false,
    val settings: AppSettings = AppSettings(),
    /** Waiting + running jobs. The running one (if any) is `activeJob`. */
    val jobs: List<QueueJob> = emptyList(),
    val lastFinished: QueueJob? = null,
    /** Ended, but its folder isn't settled yet (saving the last files, or removing a half game). */
    val closingJob: QueueJob? = null,
    val hubcap: HubcapUiState = HubcapUiState(),
    val library: LibrarySummary = LibrarySummary(),
    val updates: UpdatesUiState = UpdatesUiState(),
    /** Read it with [communityOf], which honours the privacy switch. */
    val community: CommunityUiState = CommunityUiState(),
    /** What Home suggests. */
    val discover: DiscoverUiState = DiscoverUiState(),
    /** Apps that can open the games, and the "Open in…" sheet. */
    val runners: RunnersUiState = RunnersUiState(),
    /** Versions of the games made for Android. */
    val ports: PortsUiState = PortsUiState(),
    /** Games with Denuvo or an anti-cheat. */
    val protection: ProtectionUiState = ProtectionUiState(),
    /** Which DLC comes with a download. */
    val dlc: DlcUiState = DlcUiState(),
    /** ACCELA's own updates (not the games'). */
    val appUpdate: AppUpdateState = AppUpdateState(),
    val engine: EngineInfo = EngineInfo(),
    val displays: List<StageDisplayInfo> = emptyList(),
    val permission: PermissionState = PermissionState(),
    val recentZip: RecentZip? = null,
    val destination: DestinationState = DestinationState(),
    /** Space of the volume that holds the destination folder; null when it isn't there. */
    val storageFreeBytes: Long? = null,
    val storageTotalBytes: Long? = null,
    val versionName: String = "0.1.0",
    val stageActive: Boolean = false,
) {
    val activeJob: QueueJob? get() = jobs.firstOrNull { it.status == JobStatus.RUNNING }
    val queuedJobs: List<QueueJob> get() = jobs.filter { it.status == JobStatus.QUEUED }
    val queueCount: Int get() = jobs.size
    val hasActive: Boolean get() = activeJob != null

    /** Waiting or running update job of the game installed at [path]. */
    fun updateJob(path: String): QueueJob? = jobs.firstOrNull { it.isUpdate && it.destinationOverride == path }
    val stageDisplay: StageDisplayInfo? get() = displays.firstOrNull { it.isStageCandidate }

    val homeMode: HomeMode
        get() = when {
            activeJob != null -> HomeMode.PROCESSING
            lastFinished?.status == JobStatus.FAILED -> HomeMode.ERROR
            lastFinished?.status == JobStatus.DONE -> HomeMode.SUCCESS
            else -> HomeMode.IDLE
        }

    val statusTone: StatusTone
        get() = when {
            activeJob != null -> StatusTone.ROSE
            homeMode == HomeMode.ERROR -> StatusTone.ERROR
            homeMode == HomeMode.SUCCESS -> StatusTone.SUCCESS
            hubcap.account.status in HubcapTrouble -> StatusTone.WARNING
            else -> if (ready) StatusTone.ROSE else StatusTone.NEUTRAL
        }

    /** Number of visible "steps done" for the active job (for the "01/02" hero counter). */
    val activeJobOrdinal: Int get() = (jobs.indexOfFirst { it.isActive } + 1).coerceAtLeast(1)
    val activeJobTotal: Int get() = jobs.size.coerceAtLeast(1)
}
