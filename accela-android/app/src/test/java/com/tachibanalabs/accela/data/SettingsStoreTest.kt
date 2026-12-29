package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.util.StoragePaths

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Testes do [SettingsStore] (DataStore Preferences em arquivo temporário, sem Android):
 * defaults do Thor, normalização, sincronia dynamicColor/themeMode, migração legada e
 * não vazamento da API key em `toString()`.
 */
class SettingsStoreTest {

    private val tempDir: File = Files.createTempDirectory("accela-settings-test").toFile()
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { runCatching { it.cancel() } }
        runCatching { File(tempDir, "accela_settings.preferences_pb").delete() }
        tempDir.deleteRecursively()
    }

    private fun newStore(name: String = "accela_settings"): SettingsStore {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val file = File(tempDir, "$name.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return SettingsStore(dataStore, scope)
    }

    private suspend fun SettingsStore.await(predicate: (AppSettings) -> Boolean): AppSettings =
        withTimeout(5_000) { settings.first(predicate) }

    @Test
    fun `defaults match the Thor spec`() = runBlocking {
        val store = newStore()
        val defaults = store.settings.value
        assertEquals("", defaults.hubcapApiKey)
        assertEquals(StoragePaths.defaultDestination(), defaults.destination)
        assertEquals(16, defaults.maxDownloads)
        assertTrue(defaults.runSteamless)
        assertTrue(defaults.autoSkipSingleChoice)
        assertFalse(defaults.dynamicColor)
        assertEquals("#C06C84", defaults.accentColor)
        assertTrue(defaults.gifEnabled)
        assertFalse("2ª tela é opt-in (default false)", defaults.secondScreenEnabled)
        assertEquals(SecondScreenMode.AUTO, defaults.secondScreenMode)
        assertTrue(defaults.showLogs)
        assertTrue(defaults.pureBlack)
        assertEquals("accela", defaults.themeMode)
        assertTrue(defaults.soundEnabled)
        assertTrue(defaults.notificationsEnabled)
        assertFalse(defaults.sonicUnlocked)
        assertFalse(defaults.gameNativeHintDismissed)
        assertTrue(defaults.recentSearches.isEmpty())
        assertTrue("haptics default ON", defaults.hapticsEnabled)
        assertFalse("frosted dock by default", defaults.reduceDynamicBlur)
    }

    @Test
    fun `haptics and reduce blur persist and reset to defaults`() = runBlocking {
        val store = newStore()
        store.update { it.copy(hapticsEnabled = false, reduceDynamicBlur = true) }
        val saved = store.await { !it.hapticsEnabled && it.reduceDynamicBlur }
        assertFalse(saved.hapticsEnabled)
        assertTrue(saved.reduceDynamicBlur)
        store.resetToDefaults()
        val reset = store.await { it.hapticsEnabled }
        assertFalse(reset.reduceDynamicBlur)
    }

    @Test
    fun `update switches are on by default and persist`() = runBlocking {
        val store = newStore()
        val first = store.await { true }
        assertTrue(first.autoCheckUpdates && first.notifyUpdates)
        store.update { it.copy(autoCheckUpdates = false, notifyUpdates = false) }
        assertFalse(store.await { !it.autoCheckUpdates }.notifyUpdates)
        assertFalse(store.saved().autoCheckUpdates)
        store.resetToDefaults()
        assertTrue(store.await { it.autoCheckUpdates }.notifyUpdates)
    }

    @Test
    fun `community data is on by default and the switch persists`() = runBlocking {
        val store = newStore()
        assertTrue(store.await { true }.communityEnabled)
        store.update { it.copy(communityEnabled = false) }
        assertFalse(store.await { !it.communityEnabled }.communityEnabled)
        assertFalse(store.saved().communityEnabled)
        store.resetToDefaults()
        assertTrue(store.await { it.communityEnabled }.communityEnabled)
    }

    @Test
    fun `a destination on a card is kept exactly as it is`() = runBlocking {
        val store = newStore()
        val card = "/storage/1A2B-3C4D/Games/ACCELA"
        store.update { it.copy(destination = "$card/") }
        assertEquals(card, store.await { it.destination == card }.destination)
        assertEquals(card, store.saved().destination)
    }

    @Test
    fun `setters normalize and persist values`() = runBlocking {
        val store = newStore()
        val saved = store.update { current ->
            current.copy(
                hubcapApiKey = "  Bearer sk-abcdefgh1234  ",
                destination = "  /sdcard/Games/Pc/  ",
                maxDownloads = 999,
                runSteamless = false,
                autoSkipSingleChoice = false,
                accentColor = "c06c84",
                gifEnabled = false,
                secondScreenEnabled = true,
                secondScreenMode = SecondScreenMode.FIXED_LIBRARY,
                showLogs = false,
                pureBlack = false,
                soundEnabled = true,
                notificationsEnabled = false,
                sonicUnlocked = true,
                gameNativeHintDismissed = true,
            )
        }
        assertEquals("sk-abcdefgh1234", saved.hubcapApiKey)
        assertEquals("/sdcard/Games/Pc", saved.destination)
        assertEquals(255, saved.maxDownloads)
        assertFalse(saved.runSteamless)
        assertFalse(saved.autoSkipSingleChoice)
        assertEquals("#C06C84", saved.accentColor)
        assertFalse(saved.gifEnabled)
        assertTrue(saved.secondScreenEnabled)
        assertEquals(SecondScreenMode.FIXED_LIBRARY, saved.secondScreenMode)
        assertFalse(saved.showLogs)
        assertFalse(saved.pureBlack)
        assertTrue(saved.soundEnabled)
        assertFalse(saved.notificationsEnabled)
        assertTrue(saved.sonicUnlocked)
        assertTrue(saved.gameNativeHintDismissed)

        val fromFlow = store.await { it.hubcapApiKey == "sk-abcdefgh1234" }
        assertEquals(saved, fromFlow)
    }

    @Test
    fun `individual setters work and clamp values`() = runBlocking {
        val store = newStore()
        assertEquals("sk-1234567890", store.setHubcapApiKey("sk-1234567890").hubcapApiKey)
        assertEquals(1, store.setMaxDownloads(0).maxDownloads)
        assertEquals(255, store.setMaxDownloads(1000).maxDownloads)
        assertEquals(StoragePaths.defaultDestination(), store.setDestination("   ").destination)
        assertEquals("/Games/Pc", store.setDestination("Games/Pc").destination)
        assertEquals("#112233", store.setAccentColor("#112233").accentColor)
        assertEquals("#C06C84", store.setAccentColor("não-é-cor").accentColor)
        assertTrue(store.setSecondScreenEnabled(true).secondScreenEnabled)
        assertEquals(SecondScreenMode.FIXED_PROCESSING, store.setSecondScreenMode(SecondScreenMode.FIXED_PROCESSING).secondScreenMode)
        assertEquals("", store.clearApiKey().hubcapApiKey)
    }

    @Test
    fun `dynamicColor and themeMode stay in sync`() = runBlocking {
        val store = newStore()
        val dynamic = store.setDynamicColor(true)
        assertTrue(dynamic.dynamicColor)
        assertEquals("dynamic", dynamic.themeMode)

        val accela = store.setDynamicColor(false)
        assertFalse(accela.dynamicColor)
        assertEquals("accela", accela.themeMode)

        val sonic = store.setThemeMode("sonic")
        assertFalse(sonic.dynamicColor)
        assertEquals("sonic", sonic.themeMode)

        // Desligar dynamicColor quando o tema é sonic não deve trocar o tema.
        val sonicOff = store.setDynamicColor(false)
        assertEquals("sonic", sonicOff.themeMode)
        assertFalse(sonicOff.dynamicColor)

        // Ligar dynamicColor a partir de sonic vai para dynamic.
        val toDynamic = store.setDynamicColor(true)
        assertTrue(toDynamic.dynamicColor)
        assertEquals("dynamic", toDynamic.themeMode)

        val unknown = store.setThemeMode("neon-roxo")
        assertEquals("accela", unknown.themeMode)
        assertFalse(unknown.dynamicColor)

        // `update` direto com dynamicColor=true também sincroniza themeMode.
        val viaCopy = store.update { it.copy(dynamicColor = true) }
        assertTrue(viaCopy.dynamicColor)
        assertEquals("dynamic", viaCopy.themeMode)
    }

    @Test
    fun `legacy dynamic_color and invalid stored values migrate safely`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val file = File(tempDir, "legacy.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        // Formato antigo: sem theme_mode, dynamic_color=true, max_downloads fora do range, acento inválido.
        ds.edit { prefs ->
            prefs[booleanPreferencesKey("dynamic_color")] = true
            prefs[stringPreferencesKey("hubcap_api_key")] = "legacy-key-123"
            prefs[intPreferencesKey("max_downloads")] = 999
            prefs[stringPreferencesKey("accent_color")] = "roxo"
            prefs[stringPreferencesKey("second_screen_mode")] = "fixed_library"
            prefs[stringPreferencesKey("theme_mode")] = "desconhecido"
        }
        val store = SettingsStore(ds, scope)
        val s = store.await { it.hubcapApiKey == "legacy-key-123" }
        assertTrue(s.dynamicColor)
        assertEquals("dynamic", s.themeMode)
        assertEquals(255, s.maxDownloads)
        assertEquals("#C06C84", s.accentColor)
        assertEquals(SecondScreenMode.FIXED_LIBRARY, s.secondScreenMode)
    }

    @Test
    fun `recent searches are deduped, ordered and capped at 10`() = runBlocking {
        val store = newStore()
        store.update { it.copy(recentSearches = listOf("fear", "hollow knight", "FEAR", "  ", "resident evil")) }
        val s = store.await { it.recentSearches.isNotEmpty() }
        assertEquals(listOf("fear", "hollow knight", "resident evil"), s.recentSearches)

        val added = store.addRecentSearch("fear")
        assertEquals(listOf("fear", "hollow knight", "resident evil"), added.recentSearches)

        val many = (1..12).map { "query $it" }
        val capped = store.setRecentSearches(many)
        assertEquals(10, capped.recentSearches.size)
        assertEquals("query 1", capped.recentSearches.first())

        val cleared = store.clearRecentSearches()
        assertTrue(cleared.recentSearches.isEmpty())
    }

    @Test
    fun `resetToDefaults restores everything including api key and second screen off`() = runBlocking {
        val store = newStore()
        store.update {
            it.copy(
                hubcapApiKey = "sk-secret",
                destination = "/tmp/games",
                maxDownloads = 4,
                secondScreenEnabled = true,
            )
        }
        val reset = store.resetToDefaults()
        assertEquals(AppSettings(), reset)
        assertFalse(reset.secondScreenEnabled)
        assertEquals(16, reset.maxDownloads)
        assertEquals(StoragePaths.defaultDestination(), reset.destination)
    }

    @Test
    fun `toString and maskedApiKey never expose the raw key`() = runBlocking {
        val store = newStore()
        val saved = store.update { it.copy(hubcapApiKey = "sk-super-secret-value-9876") }
        assertFalse(saved.toString().contains("sk-super-secret-value-9876"))
        assertTrue(saved.toString().contains("••"))
        assertTrue(saved.maskedApiKey.startsWith("sk-s"))
        assertTrue(saved.maskedApiKey.endsWith("9876"))
        assertFalse(saved.maskedApiKey.contains("secret"))
        assertEquals("", maskApiKey(""))
        assertEquals("••••", maskApiKey("abcd"))
        assertEquals("••••••", maskApiKey("abcdef"))
        assertTrue(maskApiKey("sk-1234567890abcdef").startsWith("sk-1"))
        assertEquals("", normalizeApiKey("Bearer   "))
        assertEquals("abc", normalizeApiKey("Bearer abc"))
        assertEquals("abcdef", normalizeApiKey("a b\nc d\te f"))
    }

    @Test
    fun `values persist across store instances`() = runBlocking {
        val name = "persist"
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val file = File(tempDir, "$name.preferences_pb")
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { file })
        val store1 = SettingsStore(ds1, scope1)
        store1.update {
            it.copy(
                hubcapApiKey = "sk-persist-123456",
                destination = "/sdcard/MyGames",
                secondScreenEnabled = true,
                secondScreenMode = SecondScreenMode.FIXED_IDLE,
                recentSearches = listOf("fear"),
            )
        }
        // Fecha o primeiro DataStore antes de abrir o mesmo arquivo.
        scopes.remove(scope1)
        scope1.cancel()
        scopes.forEach { runCatching { it.cancel() } }
        scopes.clear()
        Thread.sleep(150)

        val store2 = newStore(name)
        val loaded = store2.await { it.hubcapApiKey == "sk-persist-123456" }
        assertEquals("/sdcard/MyGames", loaded.destination)
        assertTrue(loaded.secondScreenEnabled)
        assertEquals(SecondScreenMode.FIXED_IDLE, loaded.secondScreenMode)
        assertEquals(listOf("fear"), loaded.recentSearches)
    }
}
