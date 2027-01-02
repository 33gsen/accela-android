package com.tachibanalabs.accela.data

import android.content.Context
import android.os.Environment
import com.tachibanalabs.accela.network.HiddenRoute
import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.state.AccelaBackend
import com.tachibanalabs.accela.ui.state.AppSettings as UiAppSettings
import com.tachibanalabs.accela.ui.state.EngineInfo
import com.tachibanalabs.accela.ui.state.HubcapAccount
import com.tachibanalabs.accela.ui.state.HubcapCallException
import com.tachibanalabs.accela.ui.state.HubcapErrorKind as UiHubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapFailure
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.HubcapSearchOutcome
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.state.LibraryInstallIndex
import com.tachibanalabs.accela.ui.state.LibrarySummary
import com.tachibanalabs.accela.ui.state.RecentZip
import com.tachibanalabs.accela.ui.state.SearchSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Adapter real que implementa a interface [AccelaBackend] da UI (`ui.state`) usando a camada de
 * dados: [HubcapApi]/[DefaultHubcapRepository], [SettingsStore], [GameLibraryScanner],
 * [GameNativeLauncher] e [HubcapWebSession].
 *
 * Uso no `AppController` (substitui o `FakeAccelaBackend`):
 * ```kotlin
 * AppController(app, backend = DataAccelaBackend(app))
 * ```
 *
 * Semântica:
 *  - `settings` / `updateSettings`: DataStore Preferences via [SettingsStore] (defaults do Thor;
 *    2ª tela desligada por padrão, `secondScreenEnabled=false`);
 *  - `hubcapHealth()`: nunca lança; classifica ONLINE / OFFLINE / CLOUDFLARE;
 *  - `hubcapTest/search/download`: lançam [HubcapCallException] com [HubcapFailure] mapeado de
 *    [HubcapException] (401/403/404/429/500/Cloudflare/rede/JSON inválido);
 *  - `onWebVerificationSolved()`: captura cookies/UA do WebView ([HubcapWebSession.capture]) para
 *    as próximas chamadas (inclusive download);
 *  - `scanLibrary(root)`: varredura real de `/sdcard/Games/Pc` (tolerante a permissão negada);
 *  - `recentZip()`: zip mais recente em Downloads (best-effort; null se sem permissão);
 *  - `probeEngine()`: placeholder até o lead integrar o engine (EngineBridge é da UI/lead);
 *  - `dispose()`: encerra o escopo do StateFlow.
 */
class DataAccelaBackend(
    context: Context,
    private val store: SettingsStore = SettingsStore.create(context),
    private val webSession: HubcapWebSession = HubcapWebSession(context),
    private val api: HubcapApi = HubcapApi(
        // current() ?: capture(): reutiliza o cf_clearance persistido no CookieManager
        // depois de um restart do app (capture() lê os cookies do WebView e faz flush).
        sessionProvider = webSession.sessionProvider(),
        apiKeyProvider = { store.settings.value.hubcapApiKey },
        route = HiddenRoute(HUBCAP_BASE_URL.toHttpUrl().host, RouteMemory(context)),
    ),
    private val manifestsDir: File = File(context.applicationContext.filesDir, "hubcap_manifests"),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : AccelaBackend {

    private val appContext: Context = context.applicationContext
    private val repository: HubcapRepository = DefaultHubcapRepository(
        api = api,
        apiKeyProvider = { store.settings.value.hubcapApiKey },
        manifestsDir = manifestsDir,
    )

    override val settings: StateFlow<UiAppSettings> =
        store.settings
            .map { it.toUiAppSettings() }
            .stateIn(scope, SharingStarted.Eagerly, store.settings.value.toUiAppSettings())

    // ---- Settings -----------------------------------------------------------------------------

    override suspend fun savedSettings(): UiAppSettings = store.saved().toUiAppSettings()

    override suspend fun updateSettings(transform: (UiAppSettings) -> UiAppSettings): UiAppSettings {
        val current = store.settings.value.toUiAppSettings()
        val next = transform(current)
        val saved = store.update { next.toDataAppSettings() }
        return saved.toUiAppSettings()
    }

    // ---- Engine (placeholder; bridge real é do lead/EngineBridge) -------------------------------

    override suspend fun probeEngine(): EngineInfo = EngineInfo()

    // ---- Hubcap -------------------------------------------------------------------------------

    override suspend fun hubcapHealth(): HubcapAccount = try {
        when (val result = repository.checkHealth()) {
            is HealthResult.Online -> HubcapAccount(status = HubcapStatus.ONLINE, lastCheck = nowHm())
            is HealthResult.Unhealthy -> HubcapAccount(
                status = HubcapStatus.OFFLINE,
                failure = HubcapFailure(
                    UiHubcapErrorKind.SERVER,
                    Phrase("Hubcap unavailable", "Hubcap indisponível"),
                    Phrase("Hubcap reported unavailable (${result.info.status}).", "O Hubcap respondeu como indisponível (${result.info.status})."),
                ),
                lastCheck = nowHm(),
            )
            is HealthResult.CloudflareChallenge -> {
                val failure = result.error.toHubcapFailure()
                HubcapAccount(
                    status = HubcapStatus.CLOUDFLARE,
                    failure = failure,
                    lastCheck = nowHm(),
                )
            }
            is HealthResult.Offline -> {
                val failure = result.error.toHubcapFailure()
                HubcapAccount(
                    status = HubcapStatus.OFFLINE,
                    failure = failure,
                    lastCheck = nowHm(),
                )
            }
        }
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        val failure = HubcapException.Unknown(t).toHubcapFailure()
        HubcapAccount(
            status = HubcapStatus.OFFLINE,
            failure = failure,
            lastCheck = nowHm(),
        )
    }

    override suspend fun hubcapTest(apiKey: String): HubcapAccount {
        val clean = normalizeApiKey(apiKey)
        if (clean.isEmpty()) throw HubcapCallException(HubcapException.MissingApiKey().toHubcapFailure())
        return try {
            val stats = repository.fetchStats(clean)
            HubcapAccount(
                status = HubcapStatus.ONLINE,
                username = stats.username,
                dailyUsage = stats.dailyUsage,
                dailyLimit = stats.dailyLimitOrDefault,
                totalCalls = stats.apiKeyUsageCount,
                expiresAt = formatDateBr(stats.apiKeyExpiresAt),
                canMakeRequests = stats.canMakeRequests,
                lastCheck = nowHm(),
            )
        } catch (c: CancellationException) {
            throw c
        } catch (e: HubcapException) {
            throw HubcapCallException(e.toHubcapFailure())
        } catch (t: Throwable) {
            throw HubcapCallException(HubcapException.Unknown(t).toHubcapFailure())
        }
    }

    override suspend fun hubcapSearch(
        apiKey: String,
        query: String,
        sort: SearchSort,
        includeHidden: Boolean,
    ): HubcapSearchOutcome {
        val clean = normalizeApiKey(apiKey)
        if (clean.isEmpty()) throw HubcapCallException(HubcapException.MissingApiKey().toHubcapFailure())
        val q = query.trim()
        if (q.length < 2) return HubcapSearchOutcome(emptyList(), 0, 0, 0)
        return try {
            val result = repository.search(query = q, includeHidden = includeHidden, apiKey = clean)
            val ordered = when (sort) {
                SearchSort.RELEVANCE -> result.games
                SearchSort.ALPHABETICAL -> result.games.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            }
            val rows = ordered.map { game ->
                HubcapResult(
                    appId = game.appId,
                    name = game.displayName,
                    // Hubcap only knows the size of its zip; the game size comes from Steam (PICS).
                    sizeLabel = "",
                    headerUrl = game.headerUrl,
                    manifestAvailable = game.manifestAvailable,
                )
            }
            HubcapSearchOutcome(
                results = rows,
                totalCount = result.totalCount,
                rawTotal = result.rawTotal,
                hiddenCount = if (includeHidden) 0 else result.hiddenCount,
            )
        } catch (c: CancellationException) {
            throw c
        } catch (e: HubcapException) {
            throw HubcapCallException(e.toHubcapFailure())
        } catch (t: Throwable) {
            throw HubcapCallException(HubcapException.Unknown(t).toHubcapFailure())
        }
    }

    override suspend fun hubcapDownload(apiKey: String, appId: String, onProgress: (Float?) -> Unit): File {
        val clean = normalizeApiKey(apiKey)
        if (clean.isEmpty()) throw HubcapCallException(HubcapException.MissingApiKey().toHubcapFailure())
        return try {
            repository.downloadManifest(
                appId = appId,
                onProgress = { progress -> onProgress(progress.fraction) },
                apiKey = clean,
            )
        } catch (c: CancellationException) {
            throw c
        } catch (e: HubcapException) {
            throw HubcapCallException(e.toHubcapFailure())
        } catch (t: Throwable) {
            throw HubcapCallException(HubcapException.Unknown(t).toHubcapFailure())
        }
    }

    override fun manifestFile(appId: String): File? =
        File(manifestsDir, "accela_fetch_$appId.zip").takeIf { appId.isNotBlank() && it.isFile && it.length() > 0L }

    override fun onWebVerificationSolved() {
        // Captura UA + cookies (cf_clearance) do CookieManager do WebView para as próximas chamadas.
        runCatching { webSession.capture() }
    }

    // ---- Biblioteca / zips recentes -----------------------------------------------------------

    override suspend fun scanLibrary(root: String): LibrarySummary = withContext(Dispatchers.IO) {
        val target = File(root.ifBlank { AppSettings.DEFAULT_DESTINATION })
        GameLibraryScanner.scan(target).toLibrarySummary()
    }

    override suspend fun recentZip(): RecentZip? = withContext(Dispatchers.IO) {
        runCatching {
            val candidates = ArrayList<File>(3)
            @Suppress("DEPRECATION")
            runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }
                .getOrNull()
                ?.let { candidates += it }
            candidates += File("/sdcard/Download")
            candidates += File("/storage/emulated/0/Download")
            var found: RecentZip? = null
            for (dir in candidates) {
                if (!dir.exists() || !dir.canRead()) continue
                val newest = dir.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) && it.length() > 0L && !it.name.startsWith(".") }
                    ?.maxByOrNull { it.lastModified() }
                    ?: continue
                found = RecentZip(
                    name = newest.name,
                    sizeBytes = newest.length(),
                    path = newest.absolutePath,
                    lastModified = newest.lastModified(),
                )
                break
            }
            found
        }.getOrNull()
    }

    override fun dispose() {
        scope.cancel()
    }

    /** Acesso opcional ao store/launcher para telas que precisem (Biblioteca/Ajustes). */
    val settingsStore: SettingsStore get() = store
    val gameNativeLauncher: GameNativeLauncher get() = AndroidGameNativeLauncher(appContext)

    private fun nowHm(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
}

// ---- Mapeamentos puros (testáveis em JVM) ------------------------------------------------------

/** `data.AppSettings` → `ui.state.AppSettings` (1:1; `secondScreenMode` vira nome do enum). */
fun AppSettings.toUiAppSettings(): UiAppSettings = UiAppSettings(
    hubcapApiKey = hubcapApiKey,
    destination = destination,
    maxDownloads = maxDownloads,
    runSteamless = runSteamless,
    autoSkipSingleChoice = autoSkipSingleChoice,
    keepWifi = keepWifi,
    themeMode = themeMode,
    accentColor = accentColor,
    pureBlack = pureBlack,
    gifEnabled = gifEnabled,
    secondScreenEnabled = secondScreenEnabled,
    secondScreenMode = secondScreenMode.name,
    showLogs = showLogs,
    notificationsEnabled = notificationsEnabled,
    sonicUnlocked = sonicUnlocked,
    gameNativeHintDismissed = gameNativeHintDismissed,
    recentSearches = recentSearches,
    hapticsEnabled = hapticsEnabled,
    reduceDynamicBlur = reduceDynamicBlur,
    communityEnabled = communityEnabled,
    notifyUpdates = notifyUpdates,
)

/** `ui.state.AppSettings` → `data.AppSettings` (`dynamicColor` derivado de `themeMode`). */
fun UiAppSettings.toDataAppSettings(): AppSettings {
    val theme = normalizeThemeMode(themeMode)
    return AppSettings(
        hubcapApiKey = normalizeApiKey(hubcapApiKey),
        destination = normalizeDestination(destination),
        maxDownloads = maxDownloads,
        runSteamless = runSteamless,
        autoSkipSingleChoice = autoSkipSingleChoice,
        keepWifi = keepWifi,
        dynamicColor = theme == AppSettings.THEME_MODE_DYNAMIC,
        accentColor = normalizeAccentColor(accentColor),
        gifEnabled = gifEnabled,
        secondScreenEnabled = secondScreenEnabled,
        secondScreenMode = SecondScreenMode.fromStorage(secondScreenMode),
        showLogs = showLogs,
        pureBlack = pureBlack,
        themeMode = theme,
        notificationsEnabled = notificationsEnabled,
        sonicUnlocked = sonicUnlocked,
        gameNativeHintDismissed = gameNativeHintDismissed,
        recentSearches = sanitizeRecentSearches(recentSearches),
        hapticsEnabled = hapticsEnabled,
        reduceDynamicBlur = reduceDynamicBlur,
        communityEnabled = communityEnabled,
        notifyUpdates = notifyUpdates,
    )
}

/** Traduz [HubcapException] para o [HubcapFailure] tipado que a UI já renderiza (bilíngue via `tr`). */
fun HubcapException.toHubcapFailure(): HubcapFailure = when (this) {
    is HubcapException.MissingApiKey -> HubcapFailure(
        kind = UiHubcapErrorKind.MISSING_KEY,
        titlePhrase = Phrase("Connect your Hubcap key", "Conecte sua chave do Hubcap"),
        bodyPhrase = Phrase(
            "Search and downloads use your Hubcap key. Paste it in Settings → Account.",
            "A busca e os downloads usam a sua chave do Hubcap. Cole em Ajustes → Conta.",
        ),
        technical = technical,
    )
    is HubcapException.Unauthorized -> HubcapFailure(
        kind = UiHubcapErrorKind.UNAUTHORIZED,
        titlePhrase = Phrase("Invalid or missing Hubcap key", "Chave do Hubcap inválida ou ausente"),
        bodyPhrase = Phrase("Check the key in Settings → Account.", "Confira a chave em Ajustes → Conta."),
        technical = technical,
    )
    is HubcapException.Forbidden -> HubcapFailure(
        kind = UiHubcapErrorKind.FORBIDDEN,
        titlePhrase = Phrase("Access denied", "Acesso negado"),
        bodyPhrase = Phrase(
            "Your account may be blocked, or the AppID is not accessible.",
            "Sua conta pode estar bloqueada ou o AppID não está acessível.",
        ),
        technical = technical,
    )
    is HubcapException.NotFound -> HubcapFailure(
        kind = UiHubcapErrorKind.NOT_FOUND,
        titlePhrase = Phrase("Game not found", "Jogo não encontrado"),
        bodyPhrase = Phrase(
            "Hubcap does not have this AppID, or the manifest is not available.",
            "O Hubcap não tem esse AppID ou o manifest não está disponível.",
        ),
        technical = technical,
    )
    is HubcapException.RateLimited -> HubcapFailure(
        kind = UiHubcapErrorKind.RATE_LIMITED,
        titlePhrase = Phrase("Hubcap rate limit", "Limite do Hubcap"),
        bodyPhrase = Phrase(
            "Hubcap is limiting requests right now. Wait a moment and try again.",
            "O Hubcap está limitando as requisições agora. Aguarde um instante e tente de novo.",
        ),
        technical = technical,
    )
    is HubcapException.CloudflareChallenge -> HubcapFailure(
        kind = UiHubcapErrorKind.CLOUDFLARE,
        titlePhrase = Phrase("Hubcap asked for verification", "O Hubcap pediu verificação"),
        bodyPhrase = Phrase(
            "The site blocked the request with a Cloudflare challenge. Your Hubcap key is not the problem.",
            "O site bloqueou a requisição com um desafio Cloudflare. O problema não é a sua chave do Hubcap.",
        ),
        technical = technical,
    )
    is HubcapException.Network -> HubcapFailure(
        kind = UiHubcapErrorKind.NETWORK,
        titlePhrase = if (isTimeout) Phrase("Hubcap timed out", "Tempo esgotado com o Hubcap") else Phrase("No connection to Hubcap", "Sem conexão com o Hubcap"),
        bodyPhrase = if (isTimeout) {
            Phrase(
                "Hubcap did not respond in time. Check your internet connection and try again.",
                "O Hubcap não respondeu a tempo. Verifique sua internet e tente novamente.",
            )
        } else {
            Phrase("Check your internet connection and try again.", "Verifique sua internet e tente novamente.")
        },
        technical = technical,
    )
    is HubcapException.ServerError -> HubcapFailure(
        kind = UiHubcapErrorKind.SERVER,
        titlePhrase = Phrase("Hubcap server error", "Erro no servidor do Hubcap"),
        bodyPhrase = Phrase(
            "The manifest may be corrupted or temporarily unavailable. Try again in a moment.",
            "O manifest pode estar corrompido ou temporariamente indisponível. Tente novamente em instantes.",
        ),
        technical = technical,
    )
    is HubcapException.HttpError -> HubcapFailure(
        kind = UiHubcapErrorKind.SERVER,
        titlePhrase = Phrase("Hubcap error (HTTP ${httpStatus ?: "?"})", "Erro no Hubcap (HTTP ${httpStatus ?: "?"})"),
        bodyPhrase = Phrase(
            "Hubcap responded with an unexpected error. Try again in a moment.",
            "O Hubcap respondeu com um erro inesperado. Tente novamente em instantes.",
        ),
        technical = technical,
    )
    is HubcapException.InvalidResponse -> HubcapFailure(
        kind = UiHubcapErrorKind.SERVER,
        titlePhrase = Phrase("Unexpected Hubcap response", "Resposta inesperada do Hubcap"),
        bodyPhrase = Phrase(
            "The server replied with something outside the contract. Try again.",
            "O servidor respondeu algo fora do contrato. Tente novamente.",
        ),
        technical = technical,
    )
    is HubcapException.Cancelled -> HubcapFailure(
        kind = UiHubcapErrorKind.NONE,
        titlePhrase = Phrase("Operation cancelled", "Operação cancelada"),
        bodyPhrase = Phrase("The operation was cancelled.", "A operação foi cancelada."),
        technical = technical,
    )
    is HubcapException.Unknown -> HubcapFailure(
        kind = UiHubcapErrorKind.NETWORK,
        titlePhrase = Phrase("Unexpected failure", "Falha inesperada"),
        bodyPhrase = Phrase("Could not reach Hubcap. Try again.", "Não foi possível falar com o Hubcap. Tente novamente."),
        technical = technical,
    )
}

/**
 * App-level summary of a Library scan. The installed AppID/name index is built from exactly the
 * games the Biblioteca lists (including pre-existing games without meta), so Hubcap's
 * "In library" can never point at an empty Library.
 */
private val GameItem.isPcGame: Boolean get() = (meta?.system ?: GameSystem.WINDOWS) == GameSystem.WINDOWS

internal fun LibraryScanResult.toLibrarySummary(): LibrarySummary = LibrarySummary(
    count = games.size,
    totalBytes = totalBytes,
    root = root,
    loading = false,
    // A Linux or macOS copy only serves an Android version: the PC game is still to be downloaded.
    installedAppIds = games.filter { it.isPcGame }.mapNotNull { g -> g.appId?.trim()?.takeIf { it.isNotEmpty() } }.toSet(),
    installedNameKeys = games.filter { it.isPcGame }.flatMap { g -> listOf(g.name, g.dir.name, g.meta?.name) }
        .map(LibraryInstallIndex::nameKey)
        .filter { it.isNotEmpty() }
        .toSet(),
    installed = games.map { it.toInstalledGame() },
)
