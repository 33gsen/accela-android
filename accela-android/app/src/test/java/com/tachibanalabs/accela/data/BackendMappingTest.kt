package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.util.StoragePaths

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.HubcapErrorKind as UiHubcapErrorKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Testes dos mapeamentos puros usados pelo [DataAccelaBackend] (`data.AppSettings` ↔
 * `ui.state.AppSettings`, [HubcapException] → `HubcapFailure`) e dos fakes/repositórios leves
 * (sem Android/Context).
 */
class BackendMappingTest {

    // ---- HubcapException → HubcapFailure ------------------------------------------------------

    @Test
    fun `hubcap exceptions map to the exact UI failure kinds`() {
        val missing = HubcapException.MissingApiKey().toHubcapFailure()
        assertEquals(UiHubcapErrorKind.MISSING_KEY, missing.kind)
        assertTrue(missing.title.contains("API key"))

        val unauthorized = HubcapException.Unauthorized("bad key").toHubcapFailure()
        assertEquals(UiHubcapErrorKind.UNAUTHORIZED, unauthorized.kind)
        assertEquals("Invalid or missing API key", unauthorized.title)
        assertTrue(unauthorized.technical!!.contains("HTTP 401"))

        assertEquals(UiHubcapErrorKind.FORBIDDEN, HubcapException.Forbidden().toHubcapFailure().kind)
        assertEquals(UiHubcapErrorKind.NOT_FOUND, HubcapException.NotFound().toHubcapFailure().kind)
        assertEquals(UiHubcapErrorKind.SERVER, HubcapException.ServerError(500).toHubcapFailure().kind)
        assertEquals(UiHubcapErrorKind.SERVER, HubcapException.HttpError(400).toHubcapFailure().kind)
        assertEquals(UiHubcapErrorKind.SERVER, HubcapException.InvalidResponse().toHubcapFailure().kind)

        val rate = HubcapException.RateLimited(retryAfterSeconds = 60).toHubcapFailure()
        assertEquals(UiHubcapErrorKind.RATE_LIMITED, rate.kind)
        assertEquals("Hubcap rate limit", rate.title)

        val cf = HubcapException.CloudflareChallenge(status = 403, cfRay = "abc").toHubcapFailure()
        assertEquals(UiHubcapErrorKind.CLOUDFLARE, cf.kind)
        assertEquals("Hubcap asked for verification", cf.title)
        assertTrue(cf.body.contains("not an API key error"))
        assertTrue(cf.technical!!.contains("cf-mitigated: challenge"))

        val timeout = HubcapException.Network(java.net.SocketTimeoutException("timeout"), isTimeout = true).toHubcapFailure()
        assertEquals(UiHubcapErrorKind.NETWORK, timeout.kind)
        assertEquals("Hubcap timed out", timeout.title)

        val net = HubcapException.Network(java.net.UnknownHostException("hubcapmanifest.com"), isTimeout = false).toHubcapFailure()
        assertEquals(UiHubcapErrorKind.NETWORK, net.kind)
        assertEquals("No connection to Hubcap", net.title)

        assertEquals(UiHubcapErrorKind.NONE, HubcapException.Cancelled().toHubcapFailure().kind)
    }

    @Test
    fun `hubcap exception userMessage matches the desktop messages`() {
        assertTrue(HubcapException.Unauthorized().userMessage.contains("API key inválida ou ausente"))
        assertTrue(HubcapException.Forbidden().userMessage.contains("Acesso negado"))
        assertTrue(HubcapException.NotFound().userMessage.contains("Jogo não encontrado"))
        assertTrue(HubcapException.RateLimited().userMessage.contains("Limite diário"))
        assertTrue(HubcapException.ServerError().userMessage.contains("Erro no servidor"))
        assertTrue(HubcapException.CloudflareChallenge().userMessage.contains("Cloudflare"))
        assertTrue(HubcapException.MissingApiKey().userMessage.contains("API key"))
    }

    @Test
    fun `hubcap failures and formatting follow the selected language`() {
        try {
            AppText.setLanguageForTest(AppLanguage.PT_BR)
            assertEquals("API key inválida ou ausente", HubcapException.Unauthorized("bad key").toHubcapFailure().title)
            assertEquals("O Hubcap pediu verificação", HubcapException.CloudflareChallenge(status = 403).toHubcapFailure().title)
            assertEquals("Sem conexão com o Hubcap", HubcapException.Network(java.net.UnknownHostException("hubcapmanifest.com"), isTimeout = false).toHubcapFailure().title)
            assertEquals("1,00 KB", formatBytes(1024))
            assertEquals("1,34 MB", formatBytes(1_400_000))
        } finally {
            AppText.setLanguageForTest(AppLanguage.EN)
        }
    }

    // ---- AppSettings mapping ------------------------------------------------------------------

    @Test
    fun `data settings roundtrip through UI settings preserves every field`() {
        val data = AppSettings(
            hubcapApiKey = "sk-roundtrip-123456",
            destination = "/sdcard/Games/Pc",
            maxDownloads = 8,
            autoApplyGoldberg = false,
            runSteamless = false,
            autoSkipSingleChoice = false,
            dynamicColor = true,
            accentColor = "#E6829E",
            gifEnabled = false,
            secondScreenEnabled = true,
            secondScreenMode = SecondScreenMode.FIXED_LIBRARY,
            showLogs = false,
            pureBlack = false,
            themeMode = AppSettings.THEME_MODE_DYNAMIC,
            soundEnabled = true,
            notificationsEnabled = false,
            sonicUnlocked = true,
            gameNativeHintDismissed = true,
            recentSearches = listOf("fear", "hollow knight"),
            hapticsEnabled = false,
            reduceDynamicBlur = true,
            communityEnabled = false,
            autoCheckUpdates = false,
            notifyUpdates = false,
        )
        val ui = data.toUiAppSettings()
        assertFalse(ui.communityEnabled)
        assertFalse(ui.autoCheckUpdates)
        assertFalse(ui.notifyUpdates)
        assertFalse(ui.hapticsEnabled)
        assertTrue(ui.reduceDynamicBlur)
        assertEquals("sk-roundtrip-123456", ui.hubcapApiKey)
        assertEquals("/sdcard/Games/Pc", ui.destination)
        assertEquals(8, ui.maxDownloads)
        assertFalse(ui.autoApplyGoldberg)
        assertFalse(ui.runSteamless)
        assertFalse(ui.autoSkipSingleChoice)
        assertEquals("dynamic", ui.themeMode)
        assertEquals("#E6829E", ui.accentColor)
        assertFalse(ui.pureBlack)
        assertFalse(ui.gifEnabled)
        assertTrue(ui.secondScreenEnabled)
        assertEquals("FIXED_LIBRARY", ui.secondScreenMode)
        assertFalse(ui.showLogs)
        assertTrue(ui.soundEnabled)
        assertFalse(ui.notificationsEnabled)
        assertTrue(ui.sonicUnlocked)
        assertTrue(ui.gameNativeHintDismissed)
        assertEquals(listOf("fear", "hollow knight"), ui.recentSearches)

        val back = ui.toDataAppSettings()
        assertEquals(data, back)
    }

    @Test
    fun `ui settings mapping derives dynamicColor and accepts mode synonyms`() {
        val ui = com.tachibanalabs.accela.ui.state.AppSettings(
            themeMode = "dynamic",
            secondScreenMode = "fixed_idle",
            hubcapApiKey = "  Bearer sk-abc123456789  ",
            accentColor = "c06c84",
            destination = "/sdcard/Games/Pc/",
            maxDownloads = 500,
            recentSearches = listOf("fear", "FEAR", " "),
        )
        val data = ui.toDataAppSettings()
        assertTrue(data.dynamicColor)
        assertEquals("dynamic", data.themeMode)
        assertEquals(SecondScreenMode.FIXED_IDLE, data.secondScreenMode)
        assertEquals("sk-abc123456789", data.hubcapApiKey)
        assertEquals("#C06C84", data.accentColor)
        assertEquals("/sdcard/Games/Pc", data.destination)
        assertEquals(500, data.maxDownloads) // clamp acontece no SettingsStore.update
        assertEquals(listOf("fear"), data.recentSearches)

        // Defaults do ui.state (secondScreenEnabled=false, tema accela, modo AUTO)
        val defaults = com.tachibanalabs.accela.ui.state.AppSettings().toDataAppSettings()
        assertFalse(defaults.secondScreenEnabled)
        assertEquals("accela", defaults.themeMode)
        assertFalse(defaults.dynamicColor)
        assertEquals(SecondScreenMode.AUTO, defaults.secondScreenMode)
        assertEquals(StoragePaths.defaultDestination(), defaults.destination)
        assertEquals(16, defaults.maxDownloads)

        // Sinônimos de secondScreenMode
        assertEquals(SecondScreenMode.AUTO, SecondScreenMode.fromStorage("AUTO"))
        assertEquals(SecondScreenMode.AUTO, SecondScreenMode.fromStorage("auto"))
        assertEquals(SecondScreenMode.FIXED_IDLE, SecondScreenMode.fromStorage("IDLE"))
        assertEquals(SecondScreenMode.FIXED_IDLE, SecondScreenMode.fromStorage("FIXED"))
        assertEquals(SecondScreenMode.FIXED_PROCESSING, SecondScreenMode.fromStorage("processing"))
        assertEquals(SecondScreenMode.FIXED_LIBRARY, SecondScreenMode.fromStorage("fixed_library"))
        assertEquals(SecondScreenMode.AUTO, SecondScreenMode.fromStorage("garbage"))
        assertEquals(SecondScreenMode.AUTO, SecondScreenMode.fromStorage(null))
    }

    // ---- Fakes / repositórios leves -----------------------------------------------------------

    @Test
    fun `fake hubcap repository applies real filters and simulates errors`() = runBlocking {
        val fake = FakeHubcapRepository(downloadDir = Files.createTempDirectory("accela-fake-dl").toFile())
        val outcome = fake.search("fear")
        assertEquals(1, fake.searchCalls)
        // "fear" → Fear & Hunger, Fear the Night, Fear Unleashed, The Fear Within, Fear & Loathing, F&H 2...
        assertTrue(outcome.games.any { it.name == "Fear & Hunger" })
        assertTrue(outcome.games.none { it.name.contains("Soundtrack") })
        assertTrue(outcome.games.none { it.name.contains("Demo") })
        assertTrue(outcome.hiddenCount > 0)
        assertEquals(1, outcome.games.first().name.let { if (it == "Fear & Hunger") 1 else 0 })

        // includeHidden mostra blacklist/mídia
        val hidden = fake.search("fear", includeHidden = true)
        assertTrue(hidden.games.any { it.name == "Fear & Hunger Soundtrack" })

        // Erro tipado: 401
        fake.failure = HubcapException.Unauthorized("bad")
        try {
            fake.search("fear")
            throw AssertionError("esperava HubcapException")
        } catch (e: HubcapException) {
            assertEquals(HubcapErrorKind.UNAUTHORIZED, e.kind)
        }
        fake.failure = null

        // Download grava arquivo e reporta progresso até 1.0
        val fractions = mutableListOf<Float?>()
        val file = fake.downloadManifest("1002300", onProgress = { fractions += it.fraction })
        assertTrue(file.isFile)
        assertTrue(file.name == "accela_fetch_1002300.zip")
        assertTrue(fractions.isNotEmpty())
        assertEquals(1f, fractions.last())

        // Health/stats
        assertTrue(fake.checkHealth() is HealthResult.Online)
        assertEquals("lain_iwakura", fake.fetchStats("k").username)
        fake.failure = HubcapException.CloudflareChallenge()
        assertTrue(fake.checkHealth() is HealthResult.CloudflareChallenge)
        fake.failure = null
    }

    @Test
    fun `library fakes and in-memory settings behave like the real contracts`() = runBlocking {
        // InMemorySettingsRepository implementa os setters default da interface.
        val repo = InMemorySettingsRepository()
        assertFalse(repo.settings.value.secondScreenEnabled)
        val saved = repo.setSecondScreenEnabled(true)
        assertTrue(saved.secondScreenEnabled)
        assertTrue(repo.settings.value.secondScreenEnabled)
        assertEquals(SecondScreenMode.FIXED_IDLE, repo.setSecondScreenMode(SecondScreenMode.FIXED_IDLE).secondScreenMode)
        assertEquals("sk-abc", repo.setHubcapApiKey("sk-abc").hubcapApiKey)
        assertTrue(repo.setDynamicColor(true).dynamicColor)

        // FakeLibraryRepository: scan devolve os jogos e updateGoldberg reflete no estado.
        val lib = FakeLibraryRepository()
        assertEquals(3, lib.games.value.size)
        val scan = lib.scan(File("/sdcard/Games/Pc"))
        assertEquals(3, scan.count)
        assertTrue(scan.totalBytes > 0)
        val fearDir = File("/sdcard/Games/Pc/Fear & Hunger")
        val meta = lib.updateGoldberg(fearDir, applied = true)
        assertEquals(true, meta?.goldberg)
        val updated = lib.games.value.first { it.path == fearDir.absolutePath }
        assertEquals(GoldbergStatus.APPLIED, updated.goldberg)
        assertTrue(updated.goldbergApplied)
        assertTrue(lib.scanGame(fearDir)!!.goldbergApplied)
        // Jogo de exemplo sem meta pré-existente (Megabonk) já vem com registro GameNative.
        assertEquals(601437197, lib.games.value.first { it.name == "Megabonk" }.gameNative?.appId)
    }

    @Test
    fun `sample catalog and library reflect realistic ACCELA fixtures`() {
        val catalog = sampleHubcapCatalog()
        assertTrue(catalog.any { it.name == "Fear & Hunger" && it.appId == "1002300" })
        assertTrue(catalog.any { it.name == "Fear & Hunger 2: Termina" })
        assertTrue(catalog.any { it.isSoundtrack && it.name.contains("Soundtrack") })
        val filtered = HubcapFilters.filterAndRank(catalog, "fear")
        assertEquals("Fear & Hunger", filtered.games.first().name)
        assertTrue(filtered.games.none { it.isSoundtrack || it.isDemo })
        assertTrue(filtered.games.none { it.name.contains("Beta") })

        val library = sampleLibraryGames()
        assertEquals(3, library.size)
        assertEquals(GoldbergStatus.APPLIED, library.first { it.name == "Hollow Knight" }.goldberg)
        assertTrue(library.first { it.name == "Fear & Hunger" }.hasMeta)
        assertTrue(library.first { it.name == "Megabonk" }.gameNative != null)
        // Formatação de bytes/datas usada no sizeLabel e nas stats
        assertEquals("0 B", formatBytes(0))
        assertEquals("1.00 KB", formatBytes(1024))
        assertEquals("1.34 MB", formatBytes(1_400_000))
        assertEquals("16/12/2026", formatDateBr("2026-12-16T21:02:00Z"))
        assertEquals(null, formatDateBr(null))
        // Timeline do settings: themeMode só vale se conhecido
        assertEquals("accela", normalizeThemeMode("accela"))
        assertEquals("dynamic", normalizeThemeMode("DYNAMIC"))
        assertEquals("accela", normalizeThemeMode("hackerman"))
    }
}
