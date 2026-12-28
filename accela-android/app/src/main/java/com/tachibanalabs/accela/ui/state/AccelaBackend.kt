package com.tachibanalabs.accela.ui.state

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Outcome of a filtered/ranked Hubcap search. */
data class HubcapSearchOutcome(
    val results: List<HubcapResult>,
    val totalCount: Int,
    val rawTotal: Int,
    val hiddenCount: Int,
)

/** Raised by [AccelaBackend] so the controller can map errors to UI states. */
class HubcapCallException(val failure: HubcapFailure) : Exception(failure.title)

/**
 * Data boundary for the UI. [FakeAccelaBackend] keeps the UI fully functional/demoable before
 * the real data layer + engine bridge land; `DataAccelaBackend` (when api-data's `data/` package
 * is available) implements the same interface with `SettingsStore`, `DefaultHubcapRepository`,
 * `GameLibraryScanner` and `HubcapWebSession`. See README-UI.md for the wiring notes.
 */
interface AccelaBackend {
    val settings: StateFlow<AppSettings>

    /** What is saved on disk. Right after launch [settings] still holds the defaults. */
    suspend fun savedSettings(): AppSettings = settings.value

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings

    suspend fun probeEngine(): EngineInfo

    /** Public health check (no API key). */
    suspend fun hubcapHealth(): HubcapAccount

    /** Health + `/user/stats` with [apiKey]. Throws [HubcapCallException] on failure. */
    suspend fun hubcapTest(apiKey: String): HubcapAccount

    suspend fun hubcapSearch(
        apiKey: String,
        query: String,
        sort: SearchSort,
        includeHidden: Boolean,
    ): HubcapSearchOutcome

    /** Downloads the manifest zip; returns the saved file. [onProgress] receives 0..1 (or null). */
    suspend fun hubcapDownload(apiKey: String, appId: String, onProgress: (Float?) -> Unit): File

    /** Path of the last downloaded manifest zip for [appId] (used to fill QueueJob.zipPath). */
    fun manifestFile(appId: String): File? = null

    suspend fun scanLibrary(root: String): LibrarySummary

    suspend fun recentZip(): RecentZip?

    /** Called after the WebView challenge is solved so the next request can reuse cookies. */
    fun onWebVerificationSolved() {}

    fun dispose() {}
}

/**
 * Rich fake backend: realistic Hubcap catalogue with ACCELA filters, fake API-key validation,
 * real Downloads scan for the "zip mais recente" chip, and persistent settings in
 * SharedPreferences (so Ajustes really persist across launches, even before DataStore lands).
 *
 * QA hooks (deterministic, useful to capture every error state):
 *  - API key containing "invalid"/"401" → 401; "forbidden"/"403" → 403; "limit"/"429" → 429;
 *    "cloudflare"/"cf-" → Cloudflare; "500"/"server" → 500; "offline"/"net" → network error.
 *  - Search query "cloudflare" → Cloudflare; "erro500" → 500; "limited" → 429; "forbidden" → 403.
 */
class FakeAccelaBackend(private val context: Context) : AccelaBackend {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val mutex = Mutex()
    private val _settings = MutableStateFlow(readSettings())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    // -----------------------------------------------------------------------------------------
    // Settings (persisted)
    // -----------------------------------------------------------------------------------------

    private fun readSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            hubcapApiKey = prefs.getString(KEY_API, defaults.hubcapApiKey) ?: "",
            destination = prefs.getString(KEY_DEST, defaults.destination) ?: defaults.destination,
            maxDownloads = prefs.getInt(KEY_MAX_DL, defaults.maxDownloads),
            autoApplyGoldberg = prefs.getBoolean(KEY_GOLDBERG, defaults.autoApplyGoldberg),
            runSteamless = prefs.getBoolean(KEY_STEAMLESS, defaults.runSteamless),
            autoSkipSingleChoice = prefs.getBoolean(KEY_AUTOSKIP, defaults.autoSkipSingleChoice),
            themeMode = prefs.getString(KEY_THEME, defaults.themeMode) ?: defaults.themeMode,
            accentColor = prefs.getString(KEY_ACCENT, defaults.accentColor) ?: defaults.accentColor,
            pureBlack = prefs.getBoolean(KEY_PURE_BLACK, defaults.pureBlack),
            gifEnabled = prefs.getBoolean(KEY_GIF, defaults.gifEnabled),
            secondScreenEnabled = prefs.getBoolean(KEY_SECOND_SCREEN, defaults.secondScreenEnabled),
            secondScreenMode = prefs.getString(KEY_SECOND_SCREEN_MODE, defaults.secondScreenMode) ?: defaults.secondScreenMode,
            showLogs = prefs.getBoolean(KEY_SHOW_LOGS, defaults.showLogs),
            soundEnabled = prefs.getBoolean(KEY_SOUND, defaults.soundEnabled),
            notificationsEnabled = prefs.getBoolean(KEY_NOTIF, defaults.notificationsEnabled),
            sonicUnlocked = prefs.getBoolean(KEY_SONIC, defaults.sonicUnlocked),
            gameNativeHintDismissed = prefs.getBoolean(KEY_GN_HINT, defaults.gameNativeHintDismissed),
            recentSearches = prefs.getString(KEY_RECENT_SEARCHES, "")?.split(SEP)?.filter { it.isNotBlank() } ?: emptyList(),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, defaults.hapticsEnabled),
            reduceDynamicBlur = prefs.getBoolean(KEY_REDUCE_BLUR, defaults.reduceDynamicBlur),
            communityEnabled = prefs.getBoolean(KEY_COMMUNITY, defaults.communityEnabled),
            autoCheckUpdates = prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, defaults.autoCheckUpdates),
            notifyUpdates = prefs.getBoolean(KEY_NOTIFY_UPDATES, defaults.notifyUpdates),
        )
    }

    private fun writeSettings(s: AppSettings) {
        prefs.edit()
            .putString(KEY_API, s.hubcapApiKey)
            .putString(KEY_DEST, s.destination)
            .putInt(KEY_MAX_DL, s.maxDownloads)
            .putBoolean(KEY_GOLDBERG, s.autoApplyGoldberg)
            .putBoolean(KEY_STEAMLESS, s.runSteamless)
            .putBoolean(KEY_AUTOSKIP, s.autoSkipSingleChoice)
            .putString(KEY_THEME, s.themeMode)
            .putString(KEY_ACCENT, s.accentColor)
            .putBoolean(KEY_PURE_BLACK, s.pureBlack)
            .putBoolean(KEY_GIF, s.gifEnabled)
            .putBoolean(KEY_SECOND_SCREEN, s.secondScreenEnabled)
            .putString(KEY_SECOND_SCREEN_MODE, s.secondScreenMode)
            .putBoolean(KEY_SHOW_LOGS, s.showLogs)
            .putBoolean(KEY_SOUND, s.soundEnabled)
            .putBoolean(KEY_NOTIF, s.notificationsEnabled)
            .putBoolean(KEY_SONIC, s.sonicUnlocked)
            .putBoolean(KEY_GN_HINT, s.gameNativeHintDismissed)
            .putString(KEY_RECENT_SEARCHES, s.recentSearches.joinToString(SEP))
            .putBoolean(KEY_HAPTICS, s.hapticsEnabled)
            .putBoolean(KEY_REDUCE_BLUR, s.reduceDynamicBlur)
            .putBoolean(KEY_COMMUNITY, s.communityEnabled)
            .putBoolean(KEY_AUTO_CHECK_UPDATES, s.autoCheckUpdates)
            .putBoolean(KEY_NOTIFY_UPDATES, s.notifyUpdates)
            .apply()
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings = mutex.withLock {
        val next = transform(_settings.value)
        writeSettings(next)
        _settings.value = next
        next
    }

    // -----------------------------------------------------------------------------------------
    // Engine
    // -----------------------------------------------------------------------------------------

    override suspend fun probeEngine(): EngineInfo = EngineInfo()

    // -----------------------------------------------------------------------------------------
    // Hubcap
    // -----------------------------------------------------------------------------------------

    private fun failure(kind: HubcapErrorKind, title: String, body: String, technical: String? = null) =
        HubcapFailure(kind, title, body, technical)

    private fun validateKey(apiKey: String): HubcapFailure? {
        val k = apiKey.trim()
        if (k.isEmpty()) {
            return failure(
                HubcapErrorKind.MISSING_KEY,
                tr("Connect your API key", "Conecte sua API key"),
                tr("Hubcap search uses the Morrenus API key. Paste it in Settings → Hubcap Account.", "A busca no Hubcap usa a API key do Morrenus. Cole em Ajustes → Conta Hubcap."),
            )
        }
        val l = k.lowercase(Locale.ROOT)
        return when {
            l.length < 8 || "invalid" in l || "401" in l -> failure(
                HubcapErrorKind.UNAUTHORIZED,
                tr("Invalid or missing API key", "API key inválida ou ausente"),
                tr("Check the key in Settings → Hubcap Account.", "Confira a chave em Ajustes → Conta Hubcap."),
                "HTTP 401 · Unauthorized",
            )
            "forbidden" in l || "403" in l -> failure(
                HubcapErrorKind.FORBIDDEN,
                tr("Access denied", "Acesso negado"),
                tr("Your account may be blocked, or the AppID is not accessible.", "Sua conta pode estar bloqueada ou o AppID não está acessível."),
                "HTTP 403 · Forbidden",
            )
            "limit" in l || "429" in l -> failure(
                HubcapErrorKind.RATE_LIMITED,
                tr("Daily limit exceeded", "Limite diário excedido"),
                tr("You used 100/100 requests today. Come back tomorrow or upgrade your plan.", "Você usou 100/100 requisições hoje. Volte amanhã ou aumente o plano."),
                "HTTP 429 · Too Many Requests",
            )
            "cloudflare" in l || "cf-" in l -> failure(
                HubcapErrorKind.CLOUDFLARE,
                tr("Hubcap asked for verification", "O Hubcap pediu verificação"),
                tr("The site blocked the request with a Cloudflare challenge. This is not an API key error.", "O site bloqueou a requisição com um desafio Cloudflare. Isso não é erro da sua API key."),
                "cf-mitigated: challenge · HTTP 403",
            )
            "500" in l || "server" in l -> failure(
                HubcapErrorKind.SERVER,
                tr("Hubcap server error", "Erro no servidor do Hubcap"),
                tr("Try again in a moment.", "Tente novamente em instantes."),
                "HTTP 500 · Internal Server Error",
            )
            "offline" in l || "net" in l -> failure(
                HubcapErrorKind.NETWORK,
                tr("No connection to Hubcap", "Sem conexão com o Hubcap"),
                tr("Check your internet connection.", "Verifique sua internet."),
                "java.net.UnknownHostException: hubcapmanifest.com",
            )
            else -> null
        }
    }

    override suspend fun hubcapHealth(): HubcapAccount {
        delay(350)
        return HubcapAccount(
            status = HubcapStatus.ONLINE,
            lastCheck = nowHm(),
        )
    }

    override suspend fun hubcapTest(apiKey: String): HubcapAccount {
        delay(650)
        validateKey(apiKey)?.let { throw HubcapCallException(it) }
        return onlineAccount()
    }

    private fun onlineAccount(): HubcapAccount = HubcapAccount(
        status = HubcapStatus.ONLINE,
        username = "lain_iwakura",
        dailyUsage = 12,
        dailyLimit = 100,
        totalCalls = 1234,
        expiresAt = "16/12/2026",
        canMakeRequests = true,
        lastCheck = nowHm(),
    )

    override suspend fun hubcapSearch(
        apiKey: String,
        query: String,
        sort: SearchSort,
        includeHidden: Boolean,
    ): HubcapSearchOutcome {
        delay(700)
        validateKey(apiKey)?.let { throw HubcapCallException(it) }
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty() || q.length < 2) {
            return HubcapSearchOutcome(emptyList(), 0, 0, 0)
        }
        when {
            "cloudflare" in q -> throw HubcapCallException(
                failure(
                    HubcapErrorKind.CLOUDFLARE,
                    tr("Hubcap asked for verification", "O Hubcap pediu verificação"),
                    tr("The site blocked the request with a Cloudflare challenge. This is not an API key error.", "O site bloqueou a requisição com um desafio Cloudflare. Isso não é erro da sua API key."),
                    "cf-mitigated: challenge · HTTP 403",
                ),
            )
            "erro500" in q -> throw HubcapCallException(failure(HubcapErrorKind.SERVER, tr("Hubcap server error", "Erro no servidor do Hubcap"), tr("Try again in a moment.", "Tente novamente em instantes."), "HTTP 500 · Internal Server Error"))
            "limited" in q -> throw HubcapCallException(failure(HubcapErrorKind.RATE_LIMITED, tr("Daily limit exceeded", "Limite diário excedido"), tr("You used 100/100 requests today. Come back tomorrow or upgrade your plan.", "Você usou 100/100 requisições hoje. Volte amanhã ou aumente o plano."), "HTTP 429 · Too Many Requests"))
            "forbidden" in q -> throw HubcapCallException(failure(HubcapErrorKind.FORBIDDEN, tr("Access denied", "Acesso negado"), tr("Your account may be blocked, or the AppID is not accessible.", "Sua conta pode estar bloqueada ou o AppID não está acessível."), "HTTP 403 · Forbidden"))
            "notfound" in q -> throw HubcapCallException(failure(HubcapErrorKind.NOT_FOUND, tr("Game not found", "Jogo não encontrado"), tr("Hubcap does not have this AppID.", "O Hubcap não tem esse AppID."), "HTTP 404 · Not Found"))
        }

        val normalizedQuery = normalize(q)
        val tokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
        val raw = FAKE_CATALOG.mapIndexedNotNull { index, game ->
            val norm = normalize(game.name)
            if (tokens.isNotEmpty() && tokens.all { it in norm }) index to game else null
        }
        val ranked = raw.map { (index, game) ->
            val score = relevance(normalize(game.name), normalizedQuery) + if (game.manifestSizeBytes in 1_000_000..5_000_000) 2 else 0
            Triple(index, game, score)
        }.let { list ->
            when (sort) {
                SearchSort.RELEVANCE -> list.sortedWith(compareByDescending<Triple<Int, FakeGame, Int>> { it.third }.thenBy { it.first })
                SearchSort.ALPHABETICAL -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.name })
            }
        }
        val filtered = ranked.filter { (_, game) -> includeHidden || !isHidden(game) }
        val hidden = ranked.size - filtered.size
        val results = filtered.map { (_, game) ->
            HubcapResult(
                appId = game.appId,
                name = game.name,
                sizeLabel = approxSize(demoMetaFor(game.appId, game.name).second),
                headerUrl = headerUrl(game.appId),
                manifestAvailable = game.manifestAvailable,
            )
        }
        val knownTotal = FAKE_TOTALS.entries.firstOrNull { (k, _) -> k in normalizedQuery }?.value
        val totalCount = knownTotal ?: ranked.size
        return HubcapSearchOutcome(
            results = results,
            totalCount = totalCount,
            rawTotal = ranked.size,
            hiddenCount = if (includeHidden) 0 else hidden,
        )
    }

    override suspend fun hubcapDownload(apiKey: String, appId: String, onProgress: (Float?) -> Unit): File {
        validateKey(apiKey)?.let { throw HubcapCallException(it) }
        val dir = File(context.filesDir, "hubcap_manifests").apply { mkdirs() }
        val dest = File(dir, "accela_fetch_${appId}.zip")
        val steps = 24
        for (i in 1..steps) {
            delay(90)
            onProgress(i / steps.toFloat())
        }
        // Small placeholder archive so the file is real on disk (real backend streams the zip).
        runCatching {
            dest.writeBytes(ByteArray(4096) { (it * 31 + appId.hashCode()).toByte() })
        }
        onProgress(1f)
        return dest
    }

    override fun onWebVerificationSolved() {
        // Fake backend: "Já verifiquei" simply lets the next call succeed.
    }

    override fun manifestFile(appId: String): File? =
        File(File(context.filesDir, "hubcap_manifests"), "accela_fetch_${appId}.zip").takeIf { it.exists() }

    // -----------------------------------------------------------------------------------------
    // Library / recent zip
    // -----------------------------------------------------------------------------------------

    override suspend fun scanLibrary(root: String): LibrarySummary = withContext(Dispatchers.IO) {
        // Fake summary matches the demo library; real scanner replaces this through the data adapter.
        LibrarySummary(count = 3, totalBytes = 14_200_000_000L, root = root)
    }

    override suspend fun recentZip(): RecentZip? = withContext(Dispatchers.IO) {
        runCatching {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (dir == null || !dir.exists() || !dir.canRead()) return@runCatching null
            dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) && it.length() > 0 && !it.name.startsWith(".") }
                ?.maxByOrNull { it.lastModified() }
                ?.let { RecentZip(name = it.name, sizeBytes = it.length(), path = it.absolutePath, lastModified = it.lastModified()) }
        }.getOrNull()
    }

    override fun dispose() {}

    // -----------------------------------------------------------------------------------------
    // Fake catalogue
    // -----------------------------------------------------------------------------------------

    private data class FakeGame(
        val appId: String,
        val name: String,
        val manifestSizeBytes: Long,
        val manifestAvailable: Boolean = true,
        val flags: Set<String> = emptySet(),
    )

    private fun isHidden(game: FakeGame): Boolean {
        if (!game.manifestAvailable) return true
        if (game.flags.any { it in setOf("dlc", "demo", "tool", "server", "soundtrack") }) return true
        val n = game.name.lowercase(Locale.ROOT)
        return BLACKLIST_RE.containsMatchIn(n)
    }

    private fun relevance(normName: String, normQuery: String): Int {
        if (normQuery.isEmpty()) return 0
        return when {
            normName == normQuery -> 100
            normName.startsWith(normQuery) -> 80
            normName.split(' ').any { it == normQuery } -> 65
            normQuery in normName -> 45
            else -> 20
        }
    }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    }

    private fun headerUrl(appId: String): String =
        "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$appId/header.jpg"

    private val FAKE_TOTALS = mapOf(
        "fear" to 143,
        "resident evil" to 97,
        "hollow" to 23,
    )

    private val FAKE_CATALOG: List<FakeGame> = listOf(
        // --- fear ---
        FakeGame("1002300", "Fear & Hunger", mb(1.4)),
        FakeGame("1292040", "Fear & Hunger 2: Termina", mb(2.1)),
        FakeGame("1234567", "Fear the Night", mb(0.9)),
        FakeGame("1456780", "Fear Unleashed", mb(1.7)),
        FakeGame("1456781", "The Fear Within", mb(2.3)),
        FakeGame("1456782", "Fear & Loathing", mb(1.1)),
        FakeGame("1456783", "Fear the Dark", mb(1.9)),
        FakeGame("1456784", "Fear Effect", mb(1.3)),
        FakeGame("1234568", "Fear & Hunger Soundtrack", mb(0.25), flags = setOf("soundtrack")),
        FakeGame("1234569", "Fear & Hunger Demo", mb(0.8), flags = setOf("demo")),
        FakeGame("1234570", "Fear & Hunger - OST", mb(0.18)),
        FakeGame("1292041", "Fear & Hunger 2: Termina Soundtrack", mb(0.3), flags = setOf("soundtrack")),
        FakeGame("1292042", "Fear & Hunger 2: Termina Demo", mb(1.0), flags = setOf("demo")),
        FakeGame("1456785", "Fear & Hunger Beta", mb(1.5), manifestAvailable = false),
        // --- hollow ---
        FakeGame("367520", "Hollow Knight", mb(1.8)),
        FakeGame("1030300", "Hollow Knight: Silksong", mb(2.6)),
        FakeGame("367521", "Hollow Knight: Voidheart Edition", mb(2.2)),
        FakeGame("367522", "Hollow Knight Soundtrack", mb(0.4), flags = setOf("soundtrack")),
        FakeGame("367523", "Hollow Knight Demo", mb(0.9), flags = setOf("demo")),
        // --- resident evil ---
        FakeGame("2050650", "Resident Evil 4", mb(3.1)),
        FakeGame("883710", "Resident Evil 2", mb(2.8)),
        FakeGame("952060", "Resident Evil 3", mb(2.4)),
        FakeGame("1196590", "Resident Evil Village", mb(3.6)),
        FakeGame("418370", "Resident Evil 7 Biohazard", mb(2.9)),
        FakeGame("339340", "Resident Evil 0", mb(1.9)),
        FakeGame("21690", "Resident Evil 5", mb(2.2)),
        FakeGame("221040", "Resident Evil 6", mb(2.7)),
        FakeGame("1234560", "Resident Evil Re:Verse", mb(1.6)),
        FakeGame("2050651", "Resident Evil 4 Soundtrack", mb(0.3), flags = setOf("soundtrack")),
        FakeGame("2050652", "Resident Evil 4 Demo", mb(1.2), flags = setOf("demo")),
        FakeGame("2050653", "Resident Evil 4 DLC: Separate Ways", mb(1.1), flags = setOf("dlc")),
        // --- other catalogue ---
        FakeGame("4131730", "VHOLUME", mb(6.1)),
        FakeGame("1992070", "Dread Hungers", mb(1.2)),
        FakeGame("1086940", "Baldur's Gate 3", mb(4.2)),
        FakeGame("1245620", "ELDEN RING", mb(3.9)),
        FakeGame("1091500", "Cyberpunk 2077", mb(4.5)),
        FakeGame("292030", "The Witcher 3: Wild Hunt", mb(3.1)),
        FakeGame("620", "Portal 2", mb(1.1)),
        FakeGame("400", "Portal", mb(0.7)),
        FakeGame("220", "Half-Life 2", mb(1.3)),
        FakeGame("413150", "Stardew Valley", mb(0.6)),
        FakeGame("1145360", "Hades", mb(1.5)),
    )

    private fun mb(value: Double): Long = (value * 1024.0 * 1024.0).toLong()

    companion object {
        private const val PREFS = "accela_ui_settings"
        private const val SEP = "\u001F"
        private const val KEY_API = "hubcap_api_key"
        private const val KEY_DEST = "destination"
        private const val KEY_MAX_DL = "max_downloads"
        private const val KEY_GOLDBERG = "auto_goldberg"
        private const val KEY_STEAMLESS = "run_steamless"
        private const val KEY_AUTOSKIP = "auto_skip"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ACCENT = "accent_color"
        private const val KEY_PURE_BLACK = "pure_black"
        private const val KEY_GIF = "gif_enabled"
        private const val KEY_SECOND_SCREEN = "second_screen_enabled"
        private const val KEY_SECOND_SCREEN_MODE = "second_screen_mode"
        private const val KEY_SHOW_LOGS = "show_logs"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_NOTIF = "notifications_enabled"
        private const val KEY_SONIC = "sonic_unlocked"
        private const val KEY_GN_HINT = "gamenative_hint_dismissed"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_REDUCE_BLUR = "reduce_dynamic_blur"
        private const val KEY_COMMUNITY = "community_enabled"
        private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
        private const val KEY_NOTIFY_UPDATES = "notify_updates"
        private const val KEY_RECENT_SEARCHES = "recent_searches"

        private val BLACKLIST_RE = Regex(
            "(soundtrack|\\bost\\b|\\bdlc\\b|\\bdemo\\b|\\bserver\\b|\\btool\\b|artbook|trailer|season pass|\\bplaytest\\b|\\bbeta\\b|\\bsound ?track\\b)",
        )
    }
}

/** Default API-key demo value used by `accela_demo=...` launches (never hardcoded as a real key). */
const val DEMO_API_KEY = "accela_demo_key_lain_2026"

/** Default demo searches shown as suggestion chips in demo mode (matches the mockup). */
val DEMO_RECENT_SEARCHES = listOf("fear", "hollow knight", "resident evil")

/** Maps a zip/appId to the demo game metadata used by Home (mirrors the mockup numbers). */
fun demoMetaFor(appId: String?, fileName: String): Triple<String, Long, Int> {
    val id = appId ?: Regex("(\\d{5,})").find(fileName)?.groupValues?.getOrNull(1)
    return when (id) {
        "1002300" -> Triple("Fear & Hunger", (4.8 * 1024 * 1024 * 1024).toLong(), 4)
        "1292040" -> Triple("Fear & Hunger 2: Termina", (6.4 * 1024 * 1024 * 1024).toLong(), 5)
        "4131730" -> Triple("VHOLUME", (6.1 * 1024 * 1024 * 1024).toLong(), 3)
        "1992070" -> Triple("Dread Hungers", (3.3 * 1024 * 1024 * 1024).toLong(), 3)
        else -> {
            val base = fileName.removeSuffix(".zip").removeSuffix(".ZIP").replace('_', ' ').replace('-', ' ').trim()
            val name = if (base.isBlank()) "Jogo $id" else base.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            val size = (2.0 + abs(fileName.hashCode() % 35) / 10.0) * 1024 * 1024 * 1024
            Triple(name, size.toLong(), 3)
        }
    }
}

/** Fallback brand colours for the launcher icon preview in Créditos (kept out of UI logic). */
@Suppress("unused")
internal val accelaLogoRes = R.drawable.accela_logo
