package com.tachibanalabs.accela.ui.depots

import com.tachibanalabs.accela.ui.state.DestinationState
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.util.StoragePaths
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.stage.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

// ---------------------------------------------------------------------------------------------
// Models (UI-facing; adapted from the engine `--list` / data.Depot contract)
// ---------------------------------------------------------------------------------------------

/** One depot option, ready to render. `recommendedByEngine == null` lets the local heuristic decide. */
data class DepotUi(
    val id: String,
    val description: String = "",
    val os: String? = null,
    val language: String? = null,
    val sizeBytes: Long = 0L,
    val manifestId: String? = null,
    val fileCount: Int? = null,
    val isDlc: Boolean = false,
    val dlcAppId: String? = null,
    val blacklisted: Boolean = false,
    val excluded: Boolean = false,
    val recommendedByEngine: Boolean? = null,
) {
    val osLabel: String get() = depotOsLabel(os)
    val languageLabel: String get() = depotLanguageLabel(language)
    val sizeLabel: String get() = if (sizeBytes > 0L) formatBytes(sizeBytes) else tr("size n/a", "tamanho n/d")
    val isWindowsLike: Boolean
        get() {
            val n = os?.trim()?.lowercase().orEmpty()
            return n.isEmpty() || n == "windows" || n == "win" || n == "win64" || n == "win32" || n == "neutral" || n == "neutro"
        }
    val isPreferredLanguage: Boolean
        get() {
            val n = language?.trim()?.lowercase().orEmpty()
            return n.isEmpty() || n in setOf("english", "en", "portuguese", "brazilian", "pt", "pt-br", "spanish", "es", "latam")
        }
}

/** The unzipped Hubcap manifest as the engine sees it (`--list`) before the user picks depots. */
data class DepotJob(
    val jobId: String,
    val appId: String = "",
    val gameName: String,
    val headerUrl: String? = null,
    val zipName: String? = null,
    val buildId: String? = null,
    val depots: List<DepotUi> = emptyList(),
    val totalBytes: Long = depots.sumOf { it.sizeBytes },
)

data class DepotSelectionResult(
    val jobId: String,
    val appId: String,
    val gameName: String,
    val zipName: String?,
    val selectedDepotIds: List<String>,
    val selected: List<DepotUi>,
    val destinationPath: String,
    val totalBytes: Long,
    val totalDepots: Int,
)

/** Loads the depot list for a job (fake zip / engine `--list`). */
interface DepotJobSource {
    suspend fun listDepots(jobId: String?): DepotJob
}

sealed interface DepotEvent {
    data class Confirmed(val result: DepotSelectionResult) : DepotEvent
    data class Message(val text: String) : DepotEvent
}

// ---------------------------------------------------------------------------------------------
// Smart pre-selection — documented heuristic (DESIGN_SPEC §10.3, PRODUCT_SPEC §4)
// ---------------------------------------------------------------------------------------------

/**
 * ACCELA's smart depot pre-selection for the AYN Thor (Windows + GameNative/Wine).
 *
 * The heuristic runs on top of the engine's depot list and is intentionally conservative: it only
 * **pre-selects** what is needed to play, the user can mark anything else manually.
 *
 * 1. **Never guess at**: blacklisted / engine-excluded depots, DLCs/expansions (`isDlc`; the
 *    engine's own recommendation brings them, see 5),
 *    depots with `sizeBytes == 0`, and ids in ACCELA's `DEPOT_BLACKLIST` (port of
 *    `ui/assets.py` from the desktop app, mirrored here for parity).
 * 2. **OS target = Windows** (the Thor runs GameNative/Wine): keep `windows` and neutral/empty OS;
 *    macOS/Linux variants are only pre-selected when there is no Windows depot at all (fallback).
 * 3. **Language**: keep `english`, `portuguese`/`brazilian`, `spanish` and neutral/empty; other
 *    languages (Russian, etc.) stay listed under "Outros" for manual selection.
 * 4. **Base game only**: among the eligible pool, pick the depots whose description/name says
 *    "Content" / "Conteúdo base" / "base" / "main"; if none matches (e.g. generic `Depot 1002301`),
 *    pick the largest eligible Windows depot. Never auto-select DLC/extra.
 * 5. **Engine truth first**: when the engine marks `recommendedByEngine`, that wins; the heuristic
 *    is only the fallback.
 * 6. **Fallbacks**: no Windows → largest depot + warning; no PT/EN → largest Windows depot +
 *    warning; nothing eligible at all → empty selection + warning ("marque manualmente").
 *
 * Worked example (`1002300.zip` — Fear & Hunger):
 * `1002301` "Conteúdo base" Windows/English 0,95 GB → **selected**;
 * `1002302` macOS/English 1,42 GB, `1002306` macOS/Russian 1,45 GB and `1002307` Windows/Russian
 * 0,98 GB → listed under "Outros" (not pre-selected, user may mark them).
 */
object DepotPreselect {
    /** ACCELA desktop `DEPOT_BLACKLIST` (ui/assets.py), ported 1:1. */
    val BLACKLIST_IDS: Set<String> = buildSet {
        addAll((228981..229007).map { it.toString() })
        addAll((229010..229012).map { it.toString() })
        add("229020")
        addAll((229030..229033).map { it.toString() })
        add("228990")
        add("239142")
        addAll((798541..798543).map { it.toString() })
        add("1034630")
    }

    private val BASE_DESCRIPTION = Regex("(?i)(content|conte[uú]do|base|main|jogo base|principal)")
    private val EXTRA_DESCRIPTION = Regex("(?i)(dlc|expansion|season|soundtrack|\\bost\\b|artbook|bonus|extra)")

    data class Recommendation(
        val selectedIds: Set<String>,
        val warnings: List<String>,
    )

    /** True when the depot is explicitly blocked (flag or ACCELA blacklist). */
    fun isBlocked(depot: DepotUi): Boolean = depot.excluded || depot.blacklisted || depot.id in BLACKLIST_IDS

    /** DLC/extra: flagged by the engine, a DLC app id, or an extra-only description. */
    fun isExtra(depot: DepotUi): Boolean =
        depot.isDlc || !depot.dlcAppId.isNullOrBlank() || (!BASE_DESCRIPTION.containsMatchIn(depot.description) && EXTRA_DESCRIPTION.containsMatchIn(depot.description))

    /**
     * True when the depot belongs to the "not recommended for the Thor" bucket (other OS, other
     * language, blocked or extra) and must be listed under "Outros" instead of the base group.
     */
    fun isOther(depot: DepotUi, recommendedIds: Set<String>): Boolean =
        depot.isDlc || isBlocked(depot) || depot.id !in recommendedIds

    fun recommend(depots: List<DepotUi>): Recommendation {
        if (depots.isEmpty()) return Recommendation(emptySet(), emptyList())
        val warnings = mutableListOf<String>()

        // 1) Eligible pool: ignores DLC/extra, blacklist, engine exclusions and empty depots.
        val eligible = depots.filter { (it.sizeBytes > 0L || it.recommendedByEngine == true) && !isBlocked(it) && !isExtra(it) }
        if (eligible.isEmpty()) {
            warnings += tr("Nothing was selected automatically. Choose the content yourself.", "Nada foi selecionado automaticamente. Marque o conteúdo manualmente.")
            return Recommendation(emptySet(), warnings)
        }

        // 5) Engine recommendation wins when present, DLC included, as on the game's page.
        val engineRecommended = depots.filter { it.recommendedByEngine == true && !isBlocked(it) }
        if (engineRecommended.isNotEmpty()) {
            return Recommendation(engineRecommended.map { it.id }.toSet(), warnings)
        }

        // 2) OS target = Windows (neutral allowed). Fallback to all OSes when no Windows depot.
        val windows = eligible.filter { it.isWindowsLike }
        val poolOs = if (windows.isNotEmpty()) {
            windows
        } else {
            warnings += tr("No content for Windows. Using the largest item available.", "Sem conteúdo para Windows. Usando o maior item disponível.")
            eligible
        }

        // 3) Language: PT/EN/ES or neutral. Fallback to the Windows pool when nothing matches.
        val preferredLanguage = poolOs.filter { it.isPreferredLanguage }
        val pool = if (preferredLanguage.isNotEmpty()) {
            preferredLanguage
        } else {
            warnings += tr("No content in Portuguese or English. Using the largest item available.", "Sem conteúdo em português ou inglês. Usando o maior item disponível.")
            poolOs
        }

        // 4) Base game: prefer explicit "Content"/"base" descriptions, otherwise the largest depot.
        val base = pool.filter {
            BASE_DESCRIPTION.containsMatchIn(it.description) || BASE_DESCRIPTION.containsMatchIn(it.id)
        }
        val selected = when {
            base.isNotEmpty() -> base.map { it.id }.toSet()
            else -> setOf(pool.maxByOrNull { it.sizeBytes }!!.id)
        }
        return Recommendation(selected, warnings)
    }
}

// ---------------------------------------------------------------------------------------------
// Display labels
// ---------------------------------------------------------------------------------------------

fun depotOsLabel(os: String?): String = when (os?.trim()?.lowercase().orEmpty()) {
    "", "neutral", "neutro" -> tr("Neutral", "Neutro")
    "windows", "win", "win64", "win32" -> "Windows"
    "mac", "macos", "osx", "darwin" -> "macOS"
    "linux", "steamlinuxruntime", "steamos" -> "Linux"
    else -> os!!.trim().replaceFirstChar { it.uppercase() }
}

fun depotLanguageLabel(language: String?): String = when (language?.trim()?.lowercase().orEmpty()) {
    "", "all", "todos", "neutral" -> tr("All", "Todos")
    "english", "en" -> "English"
    "portuguese", "pt" -> "Português"
    "brazilian", "pt-br", "brazilianportuguese" -> "Português (BR)"
    "spanish", "es" -> "Español"
    "latam", "latamspanish" -> "Español (LatAm)"
    "russian", "ru" -> "Русский"
    "french", "fr" -> "Français"
    "german", "de" -> "Deutsch"
    "italian", "it" -> "Italiano"
    "polish", "pl" -> "Polski"
    "japanese", "ja" -> "日本語"
    "koreana", "ko" -> "한국어"
    "schinese" -> "中文 (simpl.)"
    "tchinese" -> "中文 (trad.)"
    else -> language!!.trim().replaceFirstChar { it.uppercase() }
}

/** Default destination folder for a game: sanitises `\/:*?"<>|`, keeps accents, max 80 chars. */
fun sanitizeGameFolder(name: String, appId: String? = null): String {
    val cleaned = name.trim()
        .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trimEnd('.')
        .take(80)
        .trim()
    return cleaned.ifBlank { "Jogo_${appId?.takeIf { it.isNotBlank() } ?: "accela"}" }
}

/** Small deterministic hash used for a manifest fingerprint preview (`5893…`). */
fun manifestFingerprint(manifestId: String?): String? {
    val raw = manifestId?.takeIf { it.isNotBlank() } ?: return null
    return if (raw.length <= 12) raw else "${raw.take(8)}…"
}

// ---------------------------------------------------------------------------------------------
// Demo data — real numbers from the `1002300.zip` (Fear & Hunger) test manifest
// ---------------------------------------------------------------------------------------------

object DepotDemoData {
    private const val GB = 1024L * 1024L * 1024L

    /** Fear & Hunger (`1002300.zip`): 4 depots, 4,80 GB total; only the Windows/EN Content is recommended. */
    fun fearAndHunger(jobId: String = "1002300"): DepotJob {
        val depots = listOf(
            DepotUi(
                id = "1002301",
                description = "Conteúdo base",
                os = "windows",
                language = "english",
                sizeBytes = (0.95 * GB).toLong(),
                manifestId = "5893120741123456789",
                fileCount = 4,
            ),
            DepotUi(
                id = "1002302",
                description = "Conteúdo base (macOS)",
                os = "mac",
                language = "english",
                sizeBytes = (1.42 * GB).toLong(),
                manifestId = "5893120741123456790",
                fileCount = 4,
            ),
            DepotUi(
                id = "1002306",
                description = "Conteúdo base (macOS, russo)",
                os = "mac",
                language = "russian",
                sizeBytes = (1.45 * GB).toLong(),
                manifestId = "5893120741123456794",
                fileCount = 4,
            ),
            DepotUi(
                id = "1002307",
                description = "Conteúdo base (Windows, russo)",
                os = "windows",
                language = "russian",
                sizeBytes = (0.98 * GB).toLong(),
                manifestId = "5893120741123456795",
                fileCount = 4,
            ),
        )
        return DepotJob(
            jobId = jobId,
            appId = "1002300",
            gameName = "Fear & Hunger",
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
            zipName = "1002300.zip",
            buildId = "5893120741123456789",
            depots = depots,
        )
    }

    /** VHOLUME (`4131730.zip`): a base depot + an optional DLC, to exercise the DLC group. */
    fun vholume(jobId: String = "4131730"): DepotJob {
        val depots = listOf(
            DepotUi(
                id = "4131731",
                description = "Conteúdo base",
                os = "windows",
                language = "english",
                sizeBytes = (6.10 * GB).toLong(),
                manifestId = "7781001234567890123",
                fileCount = 12,
            ),
            DepotUi(
                id = "4131732",
                description = "Conteúdo base (macOS)",
                os = "mac",
                language = "english",
                sizeBytes = (6.30 * GB).toLong(),
                manifestId = "7781001234567890124",
                fileCount = 12,
            ),
            DepotUi(
                id = "4131735",
                description = "DLC — Trilha sonora",
                os = "windows",
                language = "english",
                sizeBytes = (0.45 * GB).toLong(),
                manifestId = "7781001234567890128",
                fileCount = 24,
                isDlc = true,
                dlcAppId = "4131739",
            ),
        )
        return DepotJob(
            jobId = jobId,
            appId = "4131730",
            gameName = "VHOLUME",
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/4131730/header.jpg",
            zipName = "4131730.zip",
            depots = depots,
        )
    }
}

/** Fake job source for previews and demo builds (no real engine); see [ZipDepotJobSource]. */
class DemoDepotJobSource(
    private val jobs: Map<String, DepotJob> = mapOf(
        "1002300" to DepotDemoData.fearAndHunger(),
        "4131730" to DepotDemoData.vholume(),
    ),
    private val defaultJobId: String = "1002300",
) : DepotJobSource {
    override suspend fun listDepots(jobId: String?): DepotJob {
        delay(220)
        return jobs[jobId] ?: jobs[defaultJobId] ?: DepotDemoData.fearAndHunger()
    }
}

// ---------------------------------------------------------------------------------------------
// UI state + controller
// ---------------------------------------------------------------------------------------------

data class DepotSelectionUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val job: DepotJob? = null,
    val selectedIds: Set<String> = emptySet(),
    val recommendedIds: Set<String> = emptySet(),
    val warnings: List<String> = emptyList(),
    val showOthers: Boolean = false,
    val folderName: String = "",
    val destinationRoot: String = StoragePaths.defaultDestination(),
    val freeBytes: Long? = null,
    /** The volume of [destinationRoot]: an SD card, or one that isn't in the device. */
    val destination: DestinationState = DestinationState(),
    val confirming: Boolean = false,
) {
    val destinationPath: String
        get() = "${destinationRoot.trimEnd('/')}/$folderName"

    val selectedDepots: List<DepotUi>
        get() = job?.depots.orEmpty().filter { it.id in selectedIds }

    val selectedBytes: Long get() = selectedDepots.sumOf { it.sizeBytes }

    /** Total of the selection; says so when some depot has no published size. */
    val selectedSizeLabel: String
        get() = when {
            selectedDepots.all { it.sizeBytes > 0L } -> formatBytes(selectedBytes)
            selectedBytes > 0L -> tr("at least ${formatBytes(selectedBytes)}", "pelo menos ${formatBytes(selectedBytes)}")
            else -> tr("size n/a", "tamanho n/d")
        }

    /** Base game depots, in manifest order (recommended / base group). */
    val baseDepots: List<DepotUi>
        get() = job?.depots.orEmpty().filter { !it.isDlc && !DepotPreselect.isOther(it, recommendedIds) }

    /** DLC / extra depots (never pre-selected). */
    val dlcDepots: List<DepotUi>
        get() = job?.depots.orEmpty().filter { it.isDlc }

    /** Non-recommended depots: other OS, other language, blacklist. Hidden behind "Mostrar". */
    val otherDepots: List<DepotUi>
        get() = job?.depots.orEmpty().filter { !it.isDlc && DepotPreselect.isOther(it, recommendedIds) }

    val totalBytesAll: Long get() = job?.totalBytes ?: job?.depots.orEmpty().sumOf { it.sizeBytes } ?: 0L

    val noWindowsWarning: Boolean
        get() = warnings.any { it.contains("Windows", ignoreCase = true) }

    val selectedCountLabel: String
        get() = tr(
            "${selectedIds.size} of ${job?.depots?.size ?: 0} selected",
            "${selectedIds.size} de ${job?.depots?.size ?: 0} selecionados",
        )

    val canConfirm: Boolean get() = !loading && !confirming && error == null && selectedIds.isNotEmpty() && !destination.missing

    /** Destination warning: the card is gone, >90% of its free space, or more than available. */
    val spaceWarning: String?
        get() {
            if (destination.missing) return StorageCopy.title(DestinationIssue.VOLUME_MISSING) + ". " + StorageCopy.message(DestinationIssue.VOLUME_MISSING)
            val free = freeBytes ?: return null
            val total = selectedBytes
            val short = if (total > 0L) total + SPACE_MARGIN_BYTES - free else 0L
            return when {
                short > 0L && destination.removable -> tr(
                    "Not enough space: ${formatBytes(short)} short on the SD card.",
                    "Espaço insuficiente: faltam ${formatBytes(short)} livres no cartão SD.",
                )
                short > 0L -> tr(
                    "Not enough space: ${formatBytes(short)} short at the destination.",
                    "Espaço insuficiente: faltam ${formatBytes(short)} livres no destino.",
                )
                free > 0 && total > (free * 0.9).toLong() -> tr(
                    "The download will use more than 90% of the free space (${formatBytes(free)}).",
                    "O download vai ocupar mais de 90% do espaço livre (${formatBytes(free)}).",
                )
                else -> null
            }
        }
}

/** What the downloader keeps free besides the game; without it the warning and its refusal disagree. */
internal const val SPACE_MARGIN_BYTES = 64L * 1024 * 1024

/**
 * State + actions for the depot selection screen. It owns the heuristic pre-selection, the
 * selected total, the destination path and the confirmation payload; the route only renders.
 */
class DepotSelectionController(
    private val source: DepotJobSource = DemoDepotJobSource(),
    destinationRoot: String = StoragePaths.defaultDestination(),
    freeBytes: Long? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DepotSelectionUiState(destinationRoot = destinationRoot, freeBytes = freeBytes))
    val state: StateFlow<DepotSelectionUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DepotEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<DepotEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null
    private var loadedJobId: String? = null

    /** Loads the depot list for [jobId] and applies the smart pre-selection. */
    fun load(jobId: String? = null) {
        loadJob?.cancel()
        _state.update { it.copy(loading = true, error = null, confirming = false) }
        loadJob = scope.launch {
            try {
                val job = source.listDepots(jobId)
                val recommendation = DepotPreselect.recommend(job.depots)
                loadedJobId = job.jobId
                _state.update { current ->
                    current.copy(
                        loading = false,
                        error = null,
                        job = job,
                        recommendedIds = recommendation.selectedIds,
                        selectedIds = recommendation.selectedIds,
                        warnings = recommendation.warnings,
                        folderName = sanitizeGameFolder(job.gameName, job.appId),
                        destinationRoot = if (current.destinationRoot.isBlank()) StoragePaths.defaultDestination() else current.destinationRoot,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = (t as? DepotListException)?.message ?: tr(
                            "Couldn't read the content of this zip (${EngineCopy.code(t.javaClass.simpleName)}).",
                            "Não foi possível ler o conteúdo deste zip (${EngineCopy.code(t.javaClass.simpleName)}).",
                        ),
                    )
                }
            }
        }
    }

    /** The destination folder and its volume, as they change under the screen. */
    fun setDestination(root: String, destination: DestinationState, freeBytes: Long?) {
        _state.update { it.copy(destinationRoot = root, destination = destination, freeBytes = freeBytes) }
    }

    /** Toggles one depot; the whole card is the touch target. */
    fun toggle(id: String) {
        _state.update { current ->
            val selected = current.selectedIds
            val next = if (id in selected) selected - id else selected + id
            current.copy(selectedIds = next)
        }
    }

    /** "Aplicar recomendados": restores the heuristic pre-selection. */
    fun applyRecommended() {
        _state.update { it.copy(selectedIds = it.recommendedIds) }
    }

    /** "Limpar": deselects everything (the CTA becomes disabled). */
    fun clearSelection() {
        _state.update { it.copy(selectedIds = emptySet()) }
    }

    fun setShowOthers(show: Boolean) {
        _state.update { it.copy(showOthers = show) }
    }

    fun setFolderName(name: String) {
        _state.update { it.copy(folderName = name.take(80)) }
    }

    /** Applies the sanitised game folder name (empty → `Jogo_<appid>`). */
    fun applyFolderName(raw: String) {
        _state.update { current ->
            val fallbackId = current.job?.appId
            current.copy(folderName = sanitizeGameFolder(raw, fallbackId))
        }
    }

    fun retry() {
        load(loadedJobId)
    }

    /** Confirms the selection and emits [DepotEvent.Confirmed] (disabled when nothing is selected). */
    fun confirm() {
        val current = _state.value
        val job = current.job ?: return
        if (!current.canConfirm) {
            if (current.selectedIds.isEmpty()) {
                scope.launch {
                    _events.emit(DepotEvent.Message(tr("Select at least one content item to download.", "Selecione ao menos um item de conteúdo para baixar.")))
                }
            }
            return
        }
        _state.update { it.copy(confirming = true) }
        scope.launch {
            delay(160) // tiny beat so the pressed state is visible on the CTA
            val result = DepotSelectionResult(
                jobId = job.jobId,
                appId = job.appId,
                gameName = job.gameName,
                zipName = job.zipName,
                selectedDepotIds = current.selectedDepots.map { it.id },
                selected = current.selectedDepots,
                destinationPath = current.destinationPath,
                totalBytes = current.selectedBytes,
                totalDepots = job.depots.size,
            )
            _state.update { it.copy(confirming = false) }
            _events.emit(DepotEvent.Confirmed(result))
        }
    }

    fun release() {
        loadJob?.cancel()
        runCatching { scope.cancel() }
    }
}

/** Demo controller factory (previews / standalone runs). */
fun demoDepotController(jobId: String? = null): DepotSelectionController =
    DepotSelectionController().also { it.load(jobId) }
