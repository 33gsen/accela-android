package com.tachibanalabs.accela.data

import android.content.Context
import android.os.Environment
import com.tachibanalabs.accela.ui.i18n.tr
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
                errorKind = UiHubcapErrorKind.SERVER,
                errorTitle = tr("Hubcap unavailable", "Hubcap indisponível"),
                errorBody = tr("Hubcap reported unavailable (${result.info.status}).", "O Hubcap respondeu como indisponível (${result.info.status})."),
                lastCheck = nowHm(),
            )
            is HealthResult.CloudflareChallenge -> {
                val failure = result.error.toHubcapFailure()
                HubcapAccount(
                    status = HubcapStatus.CLOUDFLARE,
                    errorKind = failure.kind,
                    errorTitle = failure.title,
                    errorBody = failure.body,
                    lastCheck = nowHm(),
                )
            }
            is HealthResult.Offline -> {
                val failure = result.error.toHubcapFailure()
                HubcapAccount(
                    status = HubcapStatus.OFFLINE,
                    errorKind = failure.kind,
                    errorTitle = failure.title,
                    errorBody = failure.body,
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
            errorKind = failure.kind,
            errorTitle = failure.title,
            errorBody = failure.body,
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
    autoApplyGoldberg = autoApplyGoldberg,
    runSteamless = runSteamless,
    autoSkipSingleChoice = autoSkipSingleChoice,
    themeMode = themeMode,
    accentColor = accentColor,
    pureBlack = pureBlack,
    gifEnabled = gifEnabled,
    secondScreenEnabled = secondScreenEnabled,
    secondScreenMode = secondScreenMode.name,
    showLogs = showLogs,
    soundEnabled = soundEnabled,
    notificationsEnabled = notificationsEnabled,
    sonicUnlocked = sonicUnlocked,
    gameNativeHintDismissed = gameNativeHintDismissed,
    recentSearches = recentSearches,
    hapticsEnabled = hapticsEnabled,
    reduceDynamicBlur = reduceDynamicBlur,
    communityEnabled = communityEnabled,
    autoCheckUpdates = autoCheckUpdates,
    notifyUpdates = notifyUpdates,
)

/** `ui.state.AppSettings` → `data.AppSettings` (`dynamicColor` derivado de `themeMode`). */
fun UiAppSettings.toDataAppSettings(): AppSettings {
    val theme = normalizeThemeMode(themeMode)
    return AppSettings(
        hubcapApiKey = normalizeApiKey(hubcapApiKey),
        destination = normalizeDestination(destination),
        maxDownloads = maxDownloads,
        autoApplyGoldberg = autoApplyGoldberg,
        runSteamless = runSteamless,
        autoSkipSingleChoice = autoSkipSingleChoice,
        dynamicColor = theme == AppSettings.THEME_MODE_DYNAMIC,
        accentColor = normalizeAccentColor(accentColor),
        gifEnabled = gifEnabled,
        secondScreenEnabled = secondScreenEnabled,
        secondScreenMode = SecondScreenMode.fromStorage(secondScreenMode),
        showLogs = showLogs,
        pureBlack = pureBlack,
        themeMode = theme,
        soundEnabled = soundEnabled,
        notificationsEnabled = notificationsEnabled,
        sonicUnlocked = sonicUnlocked,
        gameNativeHintDismissed = gameNativeHintDismissed,
        recentSearches = sanitizeRecentSearches(recentSearches),
        hapticsEnabled = hapticsEnabled,
        reduceDynamicBlur = reduceDynamicBlur,
        communityEnabled = communityEnabled,
        autoCheckUpdates = autoCheckUpdates,
        notifyUpdates = notifyUpdates,
    )
}

/** Traduz [HubcapException] para o [HubcapFailure] tipado que a UI já renderiza (bilíngue via `tr`). */
fun HubcapException.toHubcapFailure(): HubcapFailure = when (this) {
    is HubcapException.MissingApiKey -> HubcapFailure(
        kind = UiHubcapErrorKind.MISSING_KEY,
        title = tr("Connect your API key", "Conecte sua API key"),
        body = tr(
            "Hubcap search uses the Morrenus API key. Paste it in Settings → Hubcap Account.",
            "A busca no Hubcap usa a API key do Morrenus. Cole em Ajustes → Conta Hubcap.",
        ),
        technical = technical,
    )
    is HubcapException.Unauthorized -> HubcapFailure(
        kind = UiHubcapErrorKind.UNAUTHORIZED,
        title = tr("Invalid or missing API key", "API key inválida ou ausente"),
        body = tr("Check the key in Settings → Hubcap Account.", "Confira a chave em Ajustes → Conta Hubcap."),
        technical = technical,
    )
    is HubcapException.Forbidden -> HubcapFailure(
        kind = UiHubcapErrorKind.FORBIDDEN,
        title = tr("Access denied", "Acesso negado"),
        body = tr(
            "Your account may be blocked, or the AppID is not accessible.",
            "Sua conta pode estar bloqueada ou o AppID não está acessível.",
        ),
        technical = technical,
    )
    is HubcapException.NotFound -> HubcapFailure(
        kind = UiHubcapErrorKind.NOT_FOUND,
        title = tr("Game not found", "Jogo não encontrado"),
        body = tr(
            "Hubcap does not have this AppID, or the manifest is not available.",
            "O Hubcap não tem esse AppID ou o manifest não está disponível.",
        ),
        technical = technical,
    )
    is HubcapException.RateLimited -> HubcapFailure(
        kind = UiHubcapErrorKind.RATE_LIMITED,
        title = tr("Hubcap rate limit", "Limite do Hubcap"),
        body = tr(
            "Hubcap is limiting requests right now. Wait a moment and try again.",
            "O Hubcap está limitando as requisições agora. Aguarde um instante e tente de novo.",
        ),
        technical = technical,
    )
    is HubcapException.CloudflareChallenge -> HubcapFailure(
        kind = UiHubcapErrorKind.CLOUDFLARE,
        title = tr("Hubcap asked for verification", "O Hubcap pediu verificação"),
        body = tr(
            "The site blocked the request with a Cloudflare challenge. This is not an API key error.",
            "O site bloqueou a requisição com um desafio Cloudflare. Isso não é erro da sua API key.",
        ),
        technical = technical,
    )
    is HubcapException.Network -> HubcapFailure(
        kind = UiHubcapErrorKind.NETWORK,
        title = if (isTimeout) tr("Hubcap timed out", "Tempo esgotado com o Hubcap") else tr("No connection to Hubcap", "Sem conexão com o Hubcap"),
        body = if (isTimeout) {
            tr(
                "Hubcap did not respond in time. Check your internet connection and try again.",
                "O Hubcap não respondeu a tempo. Verifique sua internet e tente novamente.",
            )
        } else {
            tr("Check your internet connection and try again.", "Verifique sua internet e tente novamente.")
        },
        technical = technical,
    )
    is HubcapException.ServerError -> HubcapFailure(
        kind = UiHubcapErrorKind.SERVER,
        title = tr("Hubcap server error", "Erro no servidor do Hubcap"),
        body = tr(
            "The manifest may be corrupted or temporarily unavailable. Try again in a moment.",
            "O manifest pode estar corrompido ou temporariamente indisponível. Tente novamente em instantes.",
        ),
        technical = technical,
    )
    is HubcapException.HttpError -> HubcapFailure(
        kind = UiHubcapErrorKind.SERVER,
        title = tr("Hubcap error (HTTP ${httpStatus ?: "?"})", "Erro no Hubcap (HTTP ${httpStatus ?: "?"})"),
        body = tr(
            "Hubcap responded with an unexpected error. Try again in a moment.",
            "O Hubcap respondeu com um erro inesperado. Tente novamente em instantes.",
        ),
        technical = technical,
    )
    is HubcapException.InvalidResponse -> HubcapFailure(
        kind = UiHubcapErrorKind.SERVER,
        title = tr("Unexpected Hubcap response", "Resposta inesperada do Hubcap"),
        body = tr(
            "The server replied with something outside the contract. Try again.",
            "O servidor respondeu algo fora do contrato. Tente novamente.",
        ),
        technical = technical,
    )
    is HubcapException.Cancelled -> HubcapFailure(
        kind = UiHubcapErrorKind.NONE,
        title = tr("Operation cancelled", "Operação cancelada"),
        body = tr("The operation was cancelled.", "A operação foi cancelada."),
        technical = technical,
    )
    is HubcapException.Unknown -> HubcapFailure(
        kind = UiHubcapErrorKind.NETWORK,
        title = tr("Unexpected failure", "Falha inesperada"),
        body = tr("Could not reach Hubcap. Try again.", "Não foi possível falar com o Hubcap. Tente novamente."),
        technical = technical,
    )
}

/**
 * App-level summary of a Library scan. The installed AppID/name index is built from exactly the
 * games the Biblioteca lists (including pre-existing games without meta), so Hubcap's
 * "In library" can never point at an empty Library.
 */
internal fun LibraryScanResult.toLibrarySummary(): LibrarySummary = LibrarySummary(
    count = games.size,
    totalBytes = totalBytes,
    root = root,
    loading = false,
    installedAppIds = games.mapNotNull { g -> g.appId?.trim()?.takeIf { it.isNotEmpty() } }.toSet(),
    installedNameKeys = games.flatMap { g -> listOf(g.name, g.dir.name, g.meta?.name) }
        .map(LibraryInstallIndex::nameKey)
        .filter { it.isNotEmpty() }
        .toSet(),
    installed = games.map { it.toInstalledGame() },
)
