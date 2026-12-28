package com.tachibanalabs.accela.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

// ---------------------------------------------------------------------------------------------
// Hubcap
// ---------------------------------------------------------------------------------------------

/**
 * Fachada de dados do Hubcap para a UI: junta [HubcapApi] + [HubcapFilters] e resolve a API key
 * pelo [SettingsStore] (ou por override explícito, para "testar key" antes de salvar).
 *
 * `checkHealth()` nunca lança (retorna [HealthResult]); os demais métodos lançam [HubcapException].
 */
interface HubcapRepository {
    suspend fun checkHealth(): HealthResult
    suspend fun fetchStats(apiKey: String? = null): HubcapStats
    /** Busca + filtros/ordenação/dedupe do ACCELA. `apiKey = null` usa a key configurada. */
    suspend fun search(query: String, includeHidden: Boolean = false, apiKey: String? = null): HubcapSearchResult
    /** Baixa o zip em `manifestsDir/accela_fetch_<appid>.zip` e devolve o arquivo. */
    suspend fun downloadManifest(
        appId: String,
        onProgress: (DownloadProgress) -> Unit = {},
        apiKey: String? = null,
    ): File
    suspend fun downloadManifestTo(
        appId: String,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit = {},
        apiKey: String? = null,
    ): File
}

class DefaultHubcapRepository(
    private val api: HubcapApi,
    private val apiKeyProvider: () -> String? = { null },
    private val manifestsDir: File,
) : HubcapRepository {

    override suspend fun checkHealth(): HealthResult = try {
        val info = api.health()
        if (info.healthy) HealthResult.Online(info) else HealthResult.Unhealthy(info)
    } catch (e: CancellationException) {
        throw e
    } catch (e: HubcapException.CloudflareChallenge) {
        HealthResult.CloudflareChallenge(e)
    } catch (e: HubcapException) {
        HealthResult.Offline(e)
    } catch (t: Throwable) {
        HealthResult.Offline(HubcapException.Unknown(t))
    }

    override suspend fun fetchStats(apiKey: String?): HubcapStats =
        api.userStats(apiKey ?: apiKeyProvider())

    override suspend fun search(query: String, includeHidden: Boolean, apiKey: String?): HubcapSearchResult {
        val response = api.searchGames(query = query.trim(), apiKey = apiKey)
        val outcome = HubcapFilters.filterAndRank(response.games, query, includeHidden)
        return HubcapSearchResult(
            query = query,
            games = outcome.games,
            rawTotal = outcome.rawTotal,
            hiddenCount = outcome.hiddenCount,
            totalCount = response.totalCount,
        )
    }

    override suspend fun downloadManifest(
        appId: String,
        onProgress: (DownloadProgress) -> Unit,
        apiKey: String?,
    ): File {
        val safeId = appId.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifEmpty { "unknown" }
        val dest = File(manifestsDir, "accela_fetch_$safeId.zip")
        return api.downloadManifest(appId = appId.trim(), destFile = dest, onProgress = onProgress, apiKey = apiKey)
    }

    override suspend fun downloadManifestTo(
        appId: String,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit,
        apiKey: String?,
    ): File = api.downloadManifest(appId = appId.trim(), destFile = destFile, onProgress = onProgress, apiKey = apiKey)
}

/**
 * Fake rico do Hubcap para previews/testes de UI: catálogo de exemplo (Fear & Hunger etc.),
 * filtros reais via [HubcapFilters], erros configuráveis e download que grava um zip dummy.
 */
class FakeHubcapRepository(
    catalog: List<HubcapGame> = sampleHubcapCatalog(),
    private val downloadDir: File? = null,
    var healthResult: HealthResult = HealthResult.Online(HealthInfo(status = "healthy", healthy = true)),
    var stats: HubcapStats = HubcapStats(
        username = "lain_iwakura",
        dailyUsage = 12,
        dailyLimit = 100,
        apiKeyUsageCount = 1234,
        apiKeyExpiresAt = "2027-12-16T00:00:00Z",
        canMakeRequests = true,
    ),
    /** Se definido, os métodos de rede lançam este erro (simula 401/403/CF/429/500/rede). */
    var failure: HubcapException? = null,
) : HubcapRepository {
    private val catalog: List<HubcapGame> = catalog
    var searchCalls: Int = 0
        private set
    var downloadCalls: Int = 0
        private set
    var lastQuery: String? = null
        private set

    override suspend fun checkHealth(): HealthResult = failure?.let {
        if (it is HubcapException.CloudflareChallenge) HealthResult.CloudflareChallenge(it) else HealthResult.Offline(it)
    } ?: healthResult

    override suspend fun fetchStats(apiKey: String?): HubcapStats {
        failure?.let { throw it }
        return stats
    }

    override suspend fun search(query: String, includeHidden: Boolean, apiKey: String?): HubcapSearchResult {
        failure?.let { throw it }
        searchCalls++
        lastQuery = query
        val tokens = HubcapFilters.normalizeForMatch(query).split(' ').filter { it.isNotEmpty() }
        val matched = if (tokens.isEmpty()) {
            catalog
        } else {
            catalog.filter { game ->
                val norm = HubcapFilters.normalizeForMatch(game.name)
                tokens.all { it in norm }
            }
        }
        val outcome = HubcapFilters.filterAndRank(matched, query, includeHidden)
        return HubcapSearchResult(
            query = query,
            games = outcome.games,
            rawTotal = outcome.rawTotal,
            hiddenCount = outcome.hiddenCount,
            totalCount = outcome.games.size,
        )
    }

    override suspend fun downloadManifest(
        appId: String,
        onProgress: (DownloadProgress) -> Unit,
        apiKey: String?,
    ): File {
        val dir = downloadDir ?: File(System.getProperty("java.io.tmpdir"), "accela_fake_manifests")
        return downloadManifestTo(appId, File(dir, "accela_fetch_${appId.trim()}.zip"), onProgress, apiKey)
    }

    override suspend fun downloadManifestTo(
        appId: String,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit,
        apiKey: String?,
    ): File {
        failure?.let { throw it }
        downloadCalls++
        destFile.parentFile?.mkdirs()
        val total = 64L * 1024L
        var done = 0L
        while (done < total) {
            done = (done + 8L * 1024L).coerceAtMost(total)
            onProgress(DownloadProgress(done, total, done.toFloat() / total.toFloat()))
        }
        destFile.writeBytes(ByteArray(1024) { (it * 31 + appId.hashCode()).toByte() })
        return destFile
    }
}

/** Catálogo de exemplo (nomes plausíveis usados nos testes de filtros e em previews). */
fun sampleHubcapCatalog(): List<HubcapGame> = listOf(
    HubcapGame(appId = "1002300", name = "Fear & Hunger", manifestSize = 1_400_000L),
    HubcapGame(appId = "1292040", name = "Fear & Hunger 2: Termina", manifestSize = 2_100_000L),
    HubcapGame(appId = "1234567", name = "Fear the Night", manifestSize = 900_000L),
    HubcapGame(appId = "1456780", name = "Fear Unleashed", manifestSize = 1_700_000L),
    HubcapGame(appId = "1456781", name = "The Fear Within", manifestSize = 2_300_000L),
    HubcapGame(appId = "1456782", name = "Fear & Loathing", manifestSize = 1_100_000L),
    HubcapGame(appId = "1234568", name = "Fear & Hunger Soundtrack", manifestSize = 250_000L, isSoundtrack = true),
    HubcapGame(appId = "1234569", name = "Fear & Hunger Demo", manifestSize = 800_000L, isDemo = true),
    HubcapGame(appId = "1234570", name = "Fear & Hunger - OST", manifestSize = 180_000L),
    HubcapGame(appId = "1292041", name = "Fear & Hunger 2: Termina Soundtrack", manifestSize = 300_000L, isSoundtrack = true),
    HubcapGame(appId = "1456785", name = "Fear & Hunger Beta", manifestSize = 1_500_000L, manifestAvailable = false),
    HubcapGame(appId = "367520", name = "Hollow Knight", manifestSize = 1_800_000L),
    HubcapGame(appId = "2050650", name = "Resident Evil 4", manifestSize = 3_100_000L),
    HubcapGame(appId = "4131730", name = "VHOLUME", manifestSize = 6_100_000L),
    HubcapGame(appId = "367522", name = "Hollow Knight Soundtrack", manifestSize = 400_000L, isSoundtrack = true),
)

// ---------------------------------------------------------------------------------------------
// Biblioteca
// ---------------------------------------------------------------------------------------------

/** Repositório da biblioteca local: varredura + estado observável + atualização de meta pós-Goldberg. */
interface LibraryRepository {
    /** Último resultado de varredura (para a UI / Palco). */
    val games: StateFlow<List<GameItem>>

    suspend fun scan(root: File = File(AppSettings.DEFAULT_DESTINATION)): LibraryScanResult

    suspend fun scanGame(gameDir: File): GameItem?

    /** O engine aplica/remove os arquivos; aqui só atualizamos `<jogo>/.accela/meta.json`. */
    suspend fun updateGoldberg(gameDir: File, applied: Boolean): GameMeta?
}

class DefaultLibraryRepository(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : LibraryRepository {
    private val _games = MutableStateFlow<List<GameItem>>(emptyList())
    override val games: StateFlow<List<GameItem>> = _games.asStateFlow()

    override suspend fun scan(root: File): LibraryScanResult = withContext(Dispatchers.IO) {
        val result = GameLibraryScanner.scan(root)
        _games.value = result.games
        result
    }

    override suspend fun scanGame(gameDir: File): GameItem? = withContext(Dispatchers.IO) {
        val item = GameLibraryScanner.scanGame(gameDir) ?: return@withContext null
        _games.update { current ->
            if (current.any { it.path == item.path }) {
                current.map { if (it.path == item.path) item else it }
            } else {
                current + item
            }
        }
        item
    }

    override suspend fun updateGoldberg(gameDir: File, applied: Boolean): GameMeta? = withContext(Dispatchers.IO) {
        val meta = GameLibraryScanner.updateGoldbergMeta(gameDir, applied)
        if (meta != null) scanGame(gameDir)
        meta
    }
}

/** Fake da biblioteca (previews/testes): devolve jogos de exemplo e mantém o estado em memória. */
class FakeLibraryRepository(
    initial: List<GameItem> = sampleLibraryGames(),
) : LibraryRepository {
    private val _games = MutableStateFlow(initial)
    override val games: StateFlow<List<GameItem>> = _games.asStateFlow()
    var lastRoot: String? = null
        private set

    override suspend fun scan(root: File): LibraryScanResult {
        lastRoot = root.absolutePath
        return LibraryScanResult(root = root.absolutePath, games = _games.value, accessible = true)
    }

    override suspend fun scanGame(gameDir: File): GameItem? = _games.value.firstOrNull { it.path == gameDir.absolutePath }

    override suspend fun updateGoldberg(gameDir: File, applied: Boolean): GameMeta? {
        var updated: GameMeta? = null
        _games.update { list ->
            list.map { item ->
                if (item.path == gameDir.absolutePath) {
                    updated = (item.meta ?: GameMeta(appId = item.appId.orEmpty(), name = item.name)).copy(goldberg = applied)
                    item.copy(goldberg = if (applied) GoldbergStatus.APPLIED else GoldbergStatus.NOT_APPLIED, meta = updated)
                } else {
                    item
                }
            }
        }
        return updated
    }
}

/** Jogos de exemplo para previews (inclui um sem meta, como os jogos pré-existentes do Thor). */
fun sampleLibraryGames(): List<GameItem> = listOf(
    GameItem(
        path = "/sdcard/Games/Pc/Fear & Hunger",
        name = "Fear & Hunger",
        appId = "1002300",
        headerUrl = steamHeaderUrl("1002300"),
        sizeBytes = 4_800_000_000L,
        installedAt = "2026-12-16T21:02:00Z",
        installedAtMillis = 1_795_000_000_000L,
        goldberg = GoldbergStatus.NOT_APPLIED,
        hasMeta = true,
        hasExecutable = true,
        readyToPlay = true,
        buildId = "12345678",
        meta = GameMeta(
            appId = "1002300",
            name = "Fear & Hunger",
            headerUrl = steamHeaderUrl("1002300"),
            buildId = "12345678",
            installedAt = "2026-12-16T21:02:00Z",
            installedAtMillis = 1_795_000_000_000L,
            source = "hubcap",
            zipName = "accela_fetch_1002300.zip",
        ),
    ),
    GameItem(
        path = "/sdcard/Games/Pc/Hollow Knight",
        name = "Hollow Knight",
        appId = "367520",
        headerUrl = steamHeaderUrl("367520"),
        sizeBytes = 2_400_000_000L,
        installedAt = "2026-12-15T18:30:00Z",
        installedAtMillis = 1_794_000_000_000L,
        goldberg = GoldbergStatus.APPLIED,
        goldbergDetection = GoldbergDetection(steamSettingsDir = true, steamAppIdTxt = true, valveBackups = listOf("steam_api64.dll.valve")),
        steamless = true,
        hasMeta = true,
        hasExecutable = true,
        readyToPlay = true,
        meta = GameMeta(
            appId = "367520",
            name = "Hollow Knight",
            goldberg = true,
            steamless = true,
            installedAt = "2026-12-15T18:30:00Z",
            installedAtMillis = 1_794_000_000_000L,
        ),
    ),
    GameItem(
        path = "/sdcard/Games/Pc/Megabonk",
        name = "Megabonk",
        sizeBytes = 1_100_000_000L,
        installedAt = "2026-11-15T13:53:00Z",
        installedAtMillis = 1_763_000_000_000L,
        hasMeta = false,
        hasExecutable = true,
        readyToPlay = true,
        gameNative = GameNativeRegistration(appId = 601437197, source = "CUSTOM_GAME", evidence = "export:Megabonk.pcgame"),
    ),
)

// ---------------------------------------------------------------------------------------------
// Settings em memória (previews/testes)
// ---------------------------------------------------------------------------------------------

/** Implementação em memória de [SettingsRepository] (sem DataStore/Android). */
class InMemorySettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val _settings = MutableStateFlow(initial)
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        val next = transform(_settings.value)
        _settings.value = next
        return next
    }
}
