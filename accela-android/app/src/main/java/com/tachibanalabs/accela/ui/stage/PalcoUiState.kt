package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.data.InstalledDlc
import com.tachibanalabs.accela.data.protection.GameProtection
import com.tachibanalabs.accela.ui.ports.PortView
import com.tachibanalabs.accela.ui.library.UpdateView
import com.tachibanalabs.accela.ui.state.CommunityFocus
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.ThemeMode

/**
 * State model for the **Palco ACCELA** — the app's "window on the Wired" rendered on the AYN Thor
 * second screen (display 4, "Screen-2", 1080×1240 / 1240×1080) or fullscreen on screen 1 as a
 * fallback. It is deliberately independent from the shell/engine types so the Palco can be driven
 * by a `StateFlow<PalcoUiState>` from [com.tachibanalabs.accela.ui.state.AppUiState] (see
 * [PalcoAppStateAdapter]) or by the demo timeline in [PalcoDemo].
 *
 * The visual target is `design/assets/mockups/05-palco-idle.png`,
 * `03-palco-processing.png` and `07-palco-landscape.png`.
 */
enum class PalcoMode {
    /** Nothing queued: hero Lain + wordmark + invite + library/API/engine mini-stats. */
    IDLE,

    /** A job is running: "Processing: <arquivo>", stepper, ring + %, speed, queue, live console. */
    PROCESSING,

    /** Only if the engine really supports pause/resume; otherwise never emitted. */
    PAUSED,

    /** Depot selection is open on screen 1: cover + game + selected depots + total. */
    DEPOTS,

    /** Library focus: cover + name + badges + path + "pronto para jogar". */
    LIBRARY,

    /** Last job finished successfully: "PRONTO PARA JOGAR". */
    SUCCESS,

    /** Last job failed: "ALGO SAIU DO WIRED" + friendly message + technical code. */
    ERROR,
}

/** The four signature steps shown in the Palco stepper (zip → download → preparation → compatibility). */
enum class PalcoPhase(val label: String, val stepIndex: Int) {
    ZIP("ZIP", 0),
    DEPOTS("DOWNLOAD", 1),
    STEAMLESS("PREPARATION", 2),
    GOLDBERG("COMPATIBILITY", 3),
    DONE("DONE", 4),
    ;

    val isDone: Boolean get() = this == DONE
}

enum class PalcoLogLevel { DEBUG, INFO, OK, WARN, ERROR }

/** One line of the live console (already sanitised: never contains API keys or full paths). */
data class PalcoLogLine(
    val time: String,
    val module: String,
    val level: PalcoLogLevel,
    val message: String,
)

/** Mini-stats shown in idle mode: library, Hubcap API and engine. */
data class PalcoStats(
    val libraryGames: Int = 0,
    val libraryBytes: Long = 0L,
    val lastGameName: String? = null,
    val lastGameReady: Boolean = true,
    val apiOnline: Boolean? = null,
    val apiUsage: String? = null,
    /** No Hubcap key yet: the Search door leads to the setup on the main screen. */
    val needsKey: Boolean = false,
    val engineOk: Boolean? = null,
    val engineDetail: String? = null,
) {
    val libraryValue: String
        get() = if (libraryGames <= 0) "vazia" else "$libraryGames ${if (libraryGames == 1) "jogo" else "jogos"} · ${formatBytes(libraryBytes)}"

    val apiValue: String
        get() = when {
            apiOnline == true -> buildString {
                append("online")
                apiUsage?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            }
            apiOnline == false -> "offline"
            else -> "sem chave"
        }

    val engineValue: String
        get() = when {
            engineOk == true -> buildString {
                append("ok")
                engineDetail?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            }
            engineOk == false -> "indisponível"
            else -> "aguardando"
        }
}

data class PalcoQueueItem(
    val fileName: String,
    val gameName: String? = null,
    val isActive: Boolean = false,
)

/** Live job snapshot. `progress == null` renders the wavy indeterminate ring. */
data class PalcoProcessing(
    val fileName: String,
    val gameName: String? = null,
    /** Steam AppID of the job's game (cover/backdrop/accent continuity with the detail). */
    val appId: String? = null,
    val phase: PalcoPhase = PalcoPhase.ZIP,
    val progress: Float? = null,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBps: Long? = null,
    /** "Conteúdo 1 de 3" / "Lendo o zip" / "Aplicando compatibilidade…" */
    val detail: String? = null,
    val filesDone: Int? = null,
    val filesTotal: Int? = null,
    val filesLabel: String? = null,
    val queueCount: Int = 0,
    val nextFileName: String? = null,
    /** Post-processing that will really run (Settings), so the phase rail never promises more. */
    val steamlessPlanned: Boolean = true,
    val goldbergPlanned: Boolean = true,
    /** "Build 21000000 → 22529139" when the job updates an installed game; null for downloads. */
    val updateLabel: String? = null,
    /** Only DLC going into or out of an installed game: it reads as a download, not as an update. */
    val dlcOnly: Boolean = false,
) {
    val isUpdate: Boolean get() = updateLabel != null && !dlcOnly
    val percent: Int get() = ((progress ?: 0f).coerceIn(0f, 1f) * 100f).toInt()
    val bytesLabel: String
        get() = if (bytesTotal > 0L) "${formatBytes(bytesDone)} / ${formatBytes(bytesTotal)}" else ""
}

/** A marked depot, summarised as a chip on the Palco while selection is open. */
data class PalcoDepotChip(
    val id: String,
    val sizeBytes: Long = 0L,
    /** What it is, in words: "Windows · English". */
    val caption: String = "",
) {
    val label: String get() = if (sizeBytes > 0L) "$id · ${formatBytes(sizeBytes)}" else id
}

/** State while the depot selection sheet is open on screen 1. */
data class PalcoDepotSelection(
    val gameName: String,
    val appId: String? = null,
    val headerUrl: String? = null,
    val selected: List<PalcoDepotChip> = emptyList(),
    val totalDepots: Int = 0,
    val totalBytes: Long = 0L,
    val awaitingConfirmation: Boolean = true,
)

/**
 * What is known about the version of the game in focus. Blank fields are unknown and are shown as
 * such; nothing here is estimated. Filled from the app state by [withVersion], so it stays live.
 */
data class PalcoGameVersion(
    val installedBuild: String? = null,
    /** Steam's current public build and its date (epoch seconds). */
    val latestBuild: String? = null,
    val latestAtSec: Long? = null,
    /** Library folder of the installed game (what an update acts on); null when not installed. */
    val path: String? = null,
    /** Update state in the same words the Library uses; null when not installed. */
    val update: UpdateView? = null,
    /** The update is queued behind another job. */
    val waiting: Boolean = false,
    /** Another game's update is fetching its manifest: this one has to wait for its turn. */
    val held: Boolean = false,
)

/** Hubcap focus: the search result the user is looking at (or the first result). */
data class PalcoHubcapFocus(
    val appId: String,
    val name: String,
    /** Real game size from Steam ("≈ 4.9 GB"); blank while unknown. */
    val sizeLabel: String = "",
    val headerUrl: String = "",
    val downloaded: Boolean = false,
    val manifestAvailable: Boolean = true,
    val version: PalcoGameVersion = PalcoGameVersion(),
    /** Found in Search: its page starts on the side Search is showing. */
    val fromSearch: Boolean = true,
    /** The Android version the page is about; null when the game has none. */
    val port: PortView? = null,
    /** What can keep the PC version from running; null when nothing is known. */
    val protection: GameProtection? = null,
    /** Something has to be answered before its download, on the main display. */
    val asking: Boolean = false,
) {
    /** The page shows the Android version: what is known about the PC one isn't about it. */
    val onAndroid: Boolean get() = port?.android == true
}

/** Library focus: the game the user is looking at in the Biblioteca. */
data class PalcoLibraryFocus(
    val gameName: String,
    val appId: String? = null,
    val sizeBytes: Long = 0L,
    val headerUrl: String? = null,
    val goldberg: Boolean = false,
    val steamless: Boolean = false,
    val ready: Boolean = true,
    val path: String? = null,
    /** Goldberg/delete is working on the folder: an update cannot start now. */
    val busy: Boolean = false,
    val version: PalcoGameVersion = PalcoGameVersion(),
    /** Opened by its Android version, not by a PC game app. */
    val forAndroid: Boolean = false,
    val dlc: List<InstalledDlc> = emptyList(),
)

data class PalcoSuccess(
    val gameName: String,
    val appId: String? = null,
    val zipName: String? = null,
    val sizeBytes: Long = 0L,
    val depotsCount: Int = 0,
    val goldbergApplied: Boolean = false,
    val steamlessApplied: Boolean = false,
    val path: String? = null,
    /** "Updated to build 22529139" for updates; null = a new game, ready to play. */
    val updatedLabel: String? = null,
    /** The Android version it was downloaded for. */
    val port: PortView? = null,
)

data class PalcoError(
    val title: String = "Algo saiu do Wired",
    val message: String,
    val technical: String? = null,
    val hint: String? = "Veja o console na tela principal",
    /** The game that failed: keeps its art, colours and name on the error scene. */
    val gameName: String? = null,
    val appId: String? = null,
    /** 0..1 progress when it stopped (null when it never got that far). */
    val stoppedAt: Float? = null,
    /** An update stopped, not a download. */
    val isUpdate: Boolean = false,
)

/** Same scene, same facts: only the running job's numbers moved. See `AppUiState.sameWhileHidden`. */
internal fun PalcoUiState.sameWhileHidden(other: PalcoUiState): Boolean = still() == other.still()

private fun PalcoUiState.still(): PalcoUiState = copy(
    processing = processing?.copy(progress = null, bytesDone = 0L, speedBps = null, detail = null),
    footerStatus = null,
)

/**
 * Complete Palco state. Immutable and cheap to copy; the Presentation collects it through a
 * `StateFlow` and only recomposes what changed.
 */
data class PalcoUiState(
    val mode: PalcoMode = PalcoMode.IDLE,
    val stats: PalcoStats = PalcoStats(),
    val processing: PalcoProcessing? = null,
    val paused: PalcoProcessing? = null,
    val queue: List<PalcoQueueItem> = emptyList(),
    val depots: PalcoDepotSelection? = null,
    val libraryFocus: PalcoLibraryFocus? = null,
    val hubcapFocus: PalcoHubcapFocus? = null,
    /** Manifest zip fetch (Download CTA morph); see [FocusCtaPolicy]. */
    val manifestFetch: PalcoManifestFetch? = null,
    /** Community data of the game in focus; null when it is off or the game has no AppID. */
    val community: CommunityFocus? = null,
    val success: PalcoSuccess? = null,
    val error: PalcoError? = null,
    /** The main display shows the job's game. See [PalcoBridge.homeOnTop]. */
    val gameOnTop: Boolean = false,
    /** Community data of the game of the job. */
    val jobCommunity: CommunityFocus? = null,
    /** Installed runners by name; null = not known yet. */
    val runners: List<String>? = null,
    /** The main display is asking which runner to open the game in. */
    val choosingRunner: Boolean = false,
    val logs: List<PalcoLogLine> = emptyList(),
    /** Short pill in the top strip + titlebar, e.g. "FILA 2", "IDLE", "BIBLIOTECA". */
    val badge: String? = null,
    /** Right side of the bottom titlebar: "42%", "BIBLIOTECA", "PRONTO", "ERRO"… */
    val footerStatus: String? = null,
    val idleTitle: String = "Nada na fila. O Wired está esperando.",
    val idleInvite: String = "Escolha um zip do Hubcap ou busque um jogo.",
    /** "wired · 2026.12" in the top strip; pinned to the design kit version like the desktop. */
    val wiredLabel: String = "wired · 2026.12",
    val versionLabel: String = "2026.12 · wired",
    val displayLabel: String? = null,
    /** Mirrors the app appearance so the Palco window (its own Presentation) uses the same theme. */
    val themeMode: ThemeMode = ThemeMode.ACCELA,
    val accent: AccentPreset = AccentPreset.ROSE_LAIN,
    val pureBlack: Boolean = true,
    /** Mirrors Settings → Haptics so Companion touches obey the same switch. */
    val hapticsEnabled: Boolean = true,
    /** Mirrors Settings → GIFs: off keeps the Lain art, but still. */
    val gifsEnabled: Boolean = true,
) {
    /** Number shown in the top-right queue pill when nothing overrides [badge]. */
    val queueBadge: String
        get() = badge ?: when (mode) {
            PalcoMode.PROCESSING -> "FILA ${processing?.queueCount ?: queue.size}".trim()
            PalcoMode.PAUSED -> "PAUSA"
            PalcoMode.DEPOTS -> "SELEÇÃO"
            PalcoMode.LIBRARY -> "BIBLIOTECA"
            PalcoMode.SUCCESS -> "PRONTO"
            PalcoMode.ERROR -> "ERRO"
            PalcoMode.IDLE -> "IDLE"
        }
}

// ---------------------------------------------------------------------------------------------
// Formatting helpers shared by the Palco and the secondary screens.
// ---------------------------------------------------------------------------------------------

fun formatBytes(bytes: Long): String = com.tachibanalabs.accela.data.formatBytes(bytes)

fun formatSpeed(bytesPerSecond: Long?): String = com.tachibanalabs.accela.data.formatSpeed(bytesPerSecond ?: 0L)

/** "42%" — Trixie-safe: only digits and %. */
fun formatPercent(progress: Float?): String = "${((progress ?: 0f).coerceIn(0f, 1f) * 100f).toInt()}%"

fun formatCount(n: Int, singular: String, plural: String): String = "$n ${if (n == 1) singular else plural}"

// ---------------------------------------------------------------------------------------------
// Demo data (mockup 03/05/07): used by previews, the debug demo timeline and as a rich fallback
// until the real AppUiState/engine is wired. Mirrors the games in the design mockups.
// ---------------------------------------------------------------------------------------------

object PalcoDemo {
    private const val GB = 1024L * 1024L * 1024L

    val idleLogs: List<PalcoLogLine> = listOf(
        PalcoLogLine("20:42:58", "wired", PalcoLogLevel.INFO, "Sessão iniciada · aguardando um zip"),
        PalcoLogLine("20:43:00", "library", PalcoLogLevel.OK, "3 jogos encontrados em /sdcard/Games/Pc"),
    )

    val processingLogs: List<PalcoLogLine> = listOf(
        PalcoLogLine("20:43:01", "content", PalcoLogLevel.INFO, "Verificando conteúdo 1002301"),
        PalcoLogLine("20:43:02", "content", PalcoLogLevel.OK, "Baixando 2,1 / 4,8 GB · 18,4 MB/s"),
        PalcoLogLine("20:43:05", "queue", PalcoLogLevel.INFO, "4131730.zip aguardando"),
        PalcoLogLine("20:43:06", "prepare", PalcoLogLevel.INFO, "Próxima etapa: preparação"),
    )

    val defaultStats = PalcoStats(
        libraryGames = 3,
        libraryBytes = (14.2 * GB).toLong(),
        lastGameName = "Fear & Hunger",
        lastGameReady = true,
        apiOnline = true,
        apiUsage = "12/100",
        engineOk = true,
    )

    fun idle(stats: PalcoStats = defaultStats): PalcoUiState = PalcoUiState(
        mode = PalcoMode.IDLE,
        stats = stats,
        logs = idleLogs,
        footerStatus = null,
    )

    fun processing(
        progress: Float? = 0.42f,
        phase: PalcoPhase = PalcoPhase.DEPOTS,
        stats: PalcoStats = defaultStats,
    ): PalcoUiState {
        val bytesTotal = (4.8 * GB).toLong()
        val detail = when (phase) {
            PalcoPhase.ZIP -> "Lendo o zip"
            PalcoPhase.DEPOTS -> "Conteúdo 1 de 3"
            PalcoPhase.STEAMLESS -> "Preparando o jogo"
            PalcoPhase.GOLDBERG -> "Aplicando compatibilidade"
            PalcoPhase.DONE -> "Finalizando"
        }
        return PalcoUiState(
            mode = PalcoMode.PROCESSING,
            stats = stats,
            processing = PalcoProcessing(
                fileName = "1002300.zip",
                gameName = "Fear & Hunger",
                phase = phase,
                progress = progress,
                bytesDone = progress?.let { (bytesTotal * it).toLong() } ?: 0L,
                bytesTotal = bytesTotal,
                speedBps = if (phase == PalcoPhase.DEPOTS && progress != null) (18.4 * 1024 * 1024).toLong() else null,
                detail = detail,
                filesDone = 3,
                filesTotal = 7,
                queueCount = 2,
                nextFileName = "4131730.zip",
            ),
            queue = listOf(
                PalcoQueueItem("1002300.zip", "Fear & Hunger", isActive = true),
                PalcoQueueItem("4131730.zip", "VHOLUME"),
            ),
            logs = processingLogs,
            footerStatus = progress?.let { formatPercent(it) },
        )
    }

    fun paused(progress: Float = 0.42f): PalcoUiState =
        processing(progress = progress).copy(
            mode = PalcoMode.PAUSED,
            paused = processing(progress = progress).processing,
            footerStatus = formatPercent(progress),
        )

    fun depots(): PalcoUiState = PalcoUiState(
        mode = PalcoMode.DEPOTS,
        stats = defaultStats,
        depots = PalcoDepotSelection(
            gameName = "Fear & Hunger",
            appId = "1002300",
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
            selected = listOf(
                PalcoDepotChip("1002301", (0.95 * GB).toLong()),
                PalcoDepotChip("1002302", (1.42 * GB).toLong()),
                PalcoDepotChip("1002307", (0.98 * GB).toLong()),
            ),
            totalDepots = 4,
            totalBytes = (3.35 * GB).toLong(),
            awaitingConfirmation = true,
        ),
        logs = listOf(
            PalcoLogLine("20:43:10", "content", PalcoLogLevel.INFO, "4 itens de conteúdo · 3 marcados"),
            PalcoLogLine("20:43:11", "content", PalcoLogLevel.INFO, "Total selecionado: 3,35 GB"),
        ),
        badge = "SELEÇÃO",
        footerStatus = "SELECIONANDO",
    )

    fun library(): PalcoUiState = PalcoUiState(
        mode = PalcoMode.LIBRARY,
        stats = defaultStats,
        libraryFocus = PalcoLibraryFocus(
            gameName = "Fear & Hunger",
            appId = "1002300",
            sizeBytes = (0.95 * GB).toLong(),
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
            goldberg = true,
            steamless = true,
            ready = true,
            path = "/sdcard/Games/Pc/Fear & Hunger",
        ),
        logs = listOf(
            PalcoLogLine("20:44:02", "library", PalcoLogLevel.OK, "Fear & Hunger pronto para jogar"),
            PalcoLogLine("20:44:02", "library", PalcoLogLevel.INFO, "Compatibilidade aplicada"),
        ),
        badge = "BIBLIOTECA",
        footerStatus = "PRONTO",
    )

    fun success(): PalcoUiState = PalcoUiState(
        mode = PalcoMode.SUCCESS,
        stats = defaultStats,
        success = PalcoSuccess(
            gameName = "Fear & Hunger",
            zipName = "1002300.zip",
            sizeBytes = (4.8 * GB).toLong(),
            depotsCount = 3,
            goldbergApplied = true,
            steamlessApplied = true,
            path = "/sdcard/Games/Pc/Fear & Hunger",
        ),
        logs = listOf(
            PalcoLogLine("20:44:01", "content", PalcoLogLevel.OK, "Download concluído · 4,8 GB"),
            PalcoLogLine("20:44:02", "prepare", PalcoLogLevel.OK, "Jogo preparado"),
            PalcoLogLine("20:44:03", "compat", PalcoLogLevel.OK, "Compatibilidade aplicada · pronto para jogar"),
        ),
        badge = "PRONTO",
        footerStatus = "PRONTO",
        idleTitle = "Pronto para jogar",
        idleInvite = "Fear & Hunger está em /sdcard/Games/Pc/Fear & Hunger.",
    )

    fun error(): PalcoUiState = PalcoUiState(
        mode = PalcoMode.ERROR,
        stats = defaultStats,
        error = PalcoError(
            title = "Algo saiu do Wired",
            message = "Não foi possível conectar. Verifique a rede e tente de novo.",
            technical = "CONNECTION_TIMEOUT",
        ),
        logs = listOf(
            PalcoLogLine("20:43:44", "content", PalcoLogLevel.WARN, "Tentando reconectar…"),
            PalcoLogLine("20:43:52", "content", PalcoLogLevel.ERROR, "CONNECTION_TIMEOUT"),
            PalcoLogLine("20:43:52", "core", PalcoLogLevel.INFO, "Job 1002300.zip falhou"),
        ),
        badge = "ERRO",
        footerStatus = "ERRO",
        idleTitle = "Algo saiu do Wired",
        idleInvite = "Não foi possível conectar. Verifique a rede e tente de novo.",
    )

    /** Rich state for a given mode (previews, debug demo). */
    fun of(mode: PalcoMode): PalcoUiState = when (mode) {
        PalcoMode.IDLE -> idle()
        PalcoMode.PROCESSING -> processing()
        PalcoMode.PAUSED -> paused()
        PalcoMode.DEPOTS -> depots()
        PalcoMode.LIBRARY -> library()
        PalcoMode.SUCCESS -> success()
        PalcoMode.ERROR -> error()
    }

    val allModes: List<PalcoMode> = listOf(
        PalcoMode.IDLE,
        PalcoMode.PROCESSING,
        PalcoMode.DEPOTS,
        PalcoMode.LIBRARY,
        PalcoMode.SUCCESS,
        PalcoMode.ERROR,
    )
}
