package com.tachibanalabs.accela.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.io.IOException

/**
 * Repositório de preferências (StateFlow + setters suspensos). A UI e os adapters dependem desta
 * interface; [SettingsStore] é a implementação real em DataStore Preferences e fakes podem
 * implementar apenas [settings] + [update].
 */
interface SettingsRepository {
    /** Estado atual das preferências; emite a cada alteração persistida. */
    val settings: StateFlow<AppSettings>

    /** What is saved on disk. Right after launch [settings] still holds the defaults. */
    suspend fun saved(): AppSettings = settings.value

    /**
     * Aplica [transform] sobre o estado atual, normaliza/valida e persiste atomicamente.
     * Retorna o estado efetivamente salvo.
     */
    suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings

    suspend fun resetToDefaults(): AppSettings = update { AppSettings() }

    suspend fun setHubcapApiKey(key: String): AppSettings =
        update { it.copy(hubcapApiKey = normalizeApiKey(key)) }

    suspend fun clearApiKey(): AppSettings = update { it.copy(hubcapApiKey = "") }

    suspend fun setDestination(path: String): AppSettings =
        update { it.copy(destination = normalizeDestination(path)) }

    suspend fun setMaxDownloads(value: Int): AppSettings =
        update { it.copy(maxDownloads = value.coerceIn(AppSettings.MIN_MAX_DOWNLOADS, AppSettings.MAX_MAX_DOWNLOADS)) }

    suspend fun setAutoApplyGoldberg(enabled: Boolean): AppSettings =
        update { it.copy(autoApplyGoldberg = enabled) }

    suspend fun setRunSteamless(enabled: Boolean): AppSettings =
        update { it.copy(runSteamless = enabled) }

    suspend fun setAutoSkipSingleChoice(enabled: Boolean): AppSettings =
        update { it.copy(autoSkipSingleChoice = enabled) }

    /** Liga/desliga Material You mantendo `themeMode` em sincronia. */
    suspend fun setDynamicColor(enabled: Boolean): AppSettings =
        update { current ->
            val theme = when {
                enabled -> AppSettings.THEME_MODE_DYNAMIC
                current.themeMode == AppSettings.THEME_MODE_DYNAMIC -> AppSettings.THEME_MODE_ACCELA
                else -> current.themeMode
            }
            current.copy(dynamicColor = enabled, themeMode = theme)
        }

    /** Define `themeMode` ("accela" | "dynamic" | "sonic") mantendo `dynamicColor` em sincronia. */
    suspend fun setThemeMode(mode: String): AppSettings =
        update { current ->
            val theme = normalizeThemeMode(mode)
            current.copy(themeMode = theme, dynamicColor = theme == AppSettings.THEME_MODE_DYNAMIC)
        }

    suspend fun setAccentColor(hex: String): AppSettings =
        update { it.copy(accentColor = normalizeAccentColor(hex)) }

    suspend fun setGifEnabled(enabled: Boolean): AppSettings = update { it.copy(gifEnabled = enabled) }

    suspend fun setSecondScreenEnabled(enabled: Boolean): AppSettings =
        update { it.copy(secondScreenEnabled = enabled) }

    suspend fun setSecondScreenMode(mode: SecondScreenMode): AppSettings =
        update { it.copy(secondScreenMode = mode) }

    suspend fun setShowLogs(enabled: Boolean): AppSettings = update { it.copy(showLogs = enabled) }

    suspend fun setPureBlack(enabled: Boolean): AppSettings = update { it.copy(pureBlack = enabled) }

    suspend fun setSoundEnabled(enabled: Boolean): AppSettings = update { it.copy(soundEnabled = enabled) }

    suspend fun setNotificationsEnabled(enabled: Boolean): AppSettings =
        update { it.copy(notificationsEnabled = enabled) }

    suspend fun setSonicUnlocked(unlocked: Boolean): AppSettings =
        update { it.copy(sonicUnlocked = unlocked) }

    suspend fun setGameNativeHintDismissed(dismissed: Boolean): AppSettings =
        update { it.copy(gameNativeHintDismissed = dismissed) }

    suspend fun setRecentSearches(searches: List<String>): AppSettings =
        update { it.copy(recentSearches = sanitizeRecentSearches(searches)) }

    /** Adiciona [query] ao topo das buscas recentes (dedupe case-insensitive, máx. 10). */
    suspend fun addRecentSearch(query: String): AppSettings = update { current ->
        val clean = query.replace('\u001F', ' ').replace('\n', ' ').trim()
        if (clean.isEmpty()) current else current.copy(recentSearches = sanitizeRecentSearches(listOf(clean) + current.recentSearches))
    }

    suspend fun clearRecentSearches(): AppSettings = update { it.copy(recentSearches = emptyList()) }
}

/**
 * Persistência das preferências em DataStore Preferences (`files/datastore/accela_settings.preferences_pb`).
 *
 * - Leituras tolerantes: cada chave é lida com fallback para o default (tipos errados/corrupção não
 *   derrubam o app; `IOException` no fluxo emite `emptyPreferences()`).
 * - Escritas normalizadas: API key sem `Bearer `/espaços, destino absoluto, acento `#RRGGBB`,
 *   `maxDownloads` 1..255, `themeMode`/`dynamicColor` em sincronia, buscas recentes sanitizadas.
 * - Segurança: a API key fica apenas no armazenamento privado do app; nunca é logada
 *   (`AppSettings.toString()` mascara) e o manifest já usa `allowBackup=false`.
 *
 * Uso no app: `val store = SettingsStore.create(context)`; em testes JVM: `SettingsStore.createForTest(file, scope)`.
 */
class SettingsStore(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : SettingsRepository {

    override val settings: StateFlow<AppSettings> =
        dataStore.data
            .catch { e ->
                if (e is IOException) emit(emptyPreferences()) else throw e
            }
            .map { it.toAppSettings() }
            .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    override suspend fun saved(): AppSettings = try {
        dataStore.data.first().toAppSettings()
    } catch (_: IOException) {
        settings.value
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        var saved = AppSettings()
        dataStore.edit { prefs ->
            val current = prefs.toAppSettings()
            val next = normalizeSettings(transform(current))
            prefs.writeSettings(next)
            saved = next
        }
        return saved
    }

    companion object {
        const val DATASTORE_FILE_NAME: String = "accela_settings"
        private const val RECENT_SEARCH_SEPARATOR = '\u001F'
        private const val RECENT_SEARCH_SEPARATOR_ALT = '\n'

        /** Cria o store real no armazenamento privado do app (`context.filesDir/datastore/`). */
        fun create(context: Context): SettingsStore {
            val appContext = context.applicationContext
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val dataStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { appContext.preferencesDataStoreFile(DATASTORE_FILE_NAME) },
            )
            return SettingsStore(dataStore, scope)
        }

        /** Cria um store sobre um arquivo qualquer — usado nos testes JVM (sem Android). */
        fun createForTest(file: File, scope: CoroutineScope): SettingsStore {
            val dataStore = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { file },
            )
            return SettingsStore(dataStore, scope)
        }
    }

    // ---- Keys ---------------------------------------------------------------------------------

    private object Keys {
        val API_KEY = stringPreferencesKey("hubcap_api_key")
        val DESTINATION = stringPreferencesKey("destination")
        val MAX_DOWNLOADS = intPreferencesKey("max_downloads")
        val AUTO_GOLDBERG = booleanPreferencesKey("auto_apply_goldberg")
        val RUN_STEAMLESS = booleanPreferencesKey("run_steamless")
        val AUTO_SKIP = booleanPreferencesKey("auto_skip_single_choice")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val GIF_ENABLED = booleanPreferencesKey("gif_enabled")
        val SECOND_SCREEN_ENABLED = booleanPreferencesKey("second_screen_enabled")
        val SECOND_SCREEN_MODE = stringPreferencesKey("second_screen_mode")
        val SHOW_LOGS = booleanPreferencesKey("show_logs")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val SONIC_UNLOCKED = booleanPreferencesKey("sonic_unlocked")
        val GN_HINT_DISMISSED = booleanPreferencesKey("gamenative_hint_dismissed")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val REDUCE_DYNAMIC_BLUR = booleanPreferencesKey("reduce_dynamic_blur")
        val COMMUNITY_ENABLED = booleanPreferencesKey("community_enabled")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val NOTIFY_UPDATES = booleanPreferencesKey("notify_updates")
    }

    private fun Preferences.toAppSettings(): AppSettings {
        val defaults = AppSettings()

        // Tema: theme_mode é canônico quando presente; dynamic_color legado é migrado na leitura.
        val storedDynamic = safeGet(Keys.DYNAMIC_COLOR, defaults.dynamicColor)
        val storedTheme = runCatching { this[Keys.THEME_MODE] }.getOrNull()
        val themeMode = when {
            // theme_mode válido é canônico; ausente ou inválido cai no legado dynamic_color.
            themeModeOrNull(storedTheme) != null -> themeModeOrNull(storedTheme)!!
            storedDynamic -> AppSettings.THEME_MODE_DYNAMIC
            else -> AppSettings.THEME_MODE_ACCELA
        }
        val dynamicColor = themeMode == AppSettings.THEME_MODE_DYNAMIC

        return AppSettings(
            hubcapApiKey = normalizeApiKey(safeGet(Keys.API_KEY, defaults.hubcapApiKey)),
            destination = normalizeDestination(safeGet(Keys.DESTINATION, defaults.destination)),
            maxDownloads = safeGet(Keys.MAX_DOWNLOADS, defaults.maxDownloads)
                .coerceIn(AppSettings.MIN_MAX_DOWNLOADS, AppSettings.MAX_MAX_DOWNLOADS),
            autoApplyGoldberg = safeGet(Keys.AUTO_GOLDBERG, defaults.autoApplyGoldberg),
            runSteamless = safeGet(Keys.RUN_STEAMLESS, defaults.runSteamless),
            autoSkipSingleChoice = safeGet(Keys.AUTO_SKIP, defaults.autoSkipSingleChoice),
            dynamicColor = dynamicColor,
            accentColor = normalizeAccentColor(safeGet(Keys.ACCENT_COLOR, defaults.accentColor)),
            gifEnabled = safeGet(Keys.GIF_ENABLED, defaults.gifEnabled),
            secondScreenEnabled = safeGet(Keys.SECOND_SCREEN_ENABLED, defaults.secondScreenEnabled),
            secondScreenMode = SecondScreenMode.fromStorage(
                runCatching { this[Keys.SECOND_SCREEN_MODE] }.getOrNull(),
            ),
            showLogs = safeGet(Keys.SHOW_LOGS, defaults.showLogs),
            pureBlack = safeGet(Keys.PURE_BLACK, defaults.pureBlack),
            themeMode = themeMode,
            soundEnabled = safeGet(Keys.SOUND_ENABLED, defaults.soundEnabled),
            notificationsEnabled = safeGet(Keys.NOTIFICATIONS_ENABLED, defaults.notificationsEnabled),
            sonicUnlocked = safeGet(Keys.SONIC_UNLOCKED, defaults.sonicUnlocked),
            gameNativeHintDismissed = safeGet(Keys.GN_HINT_DISMISSED, defaults.gameNativeHintDismissed),
            recentSearches = decodeRecentSearches(runCatching { this[Keys.RECENT_SEARCHES] }.getOrNull()),
            hapticsEnabled = safeGet(Keys.HAPTICS_ENABLED, defaults.hapticsEnabled),
            reduceDynamicBlur = safeGet(Keys.REDUCE_DYNAMIC_BLUR, defaults.reduceDynamicBlur),
            communityEnabled = safeGet(Keys.COMMUNITY_ENABLED, defaults.communityEnabled),
            autoCheckUpdates = safeGet(Keys.AUTO_CHECK_UPDATES, defaults.autoCheckUpdates),
            notifyUpdates = safeGet(Keys.NOTIFY_UPDATES, defaults.notifyUpdates),
        )
    }

    private fun MutablePreferences.writeSettings(s: AppSettings) {
        this[Keys.API_KEY] = s.hubcapApiKey
        this[Keys.DESTINATION] = s.destination
        this[Keys.MAX_DOWNLOADS] = s.maxDownloads
        this[Keys.AUTO_GOLDBERG] = s.autoApplyGoldberg
        this[Keys.RUN_STEAMLESS] = s.runSteamless
        this[Keys.AUTO_SKIP] = s.autoSkipSingleChoice
        this[Keys.DYNAMIC_COLOR] = s.dynamicColor
        this[Keys.THEME_MODE] = s.themeMode
        this[Keys.ACCENT_COLOR] = s.accentColor
        this[Keys.GIF_ENABLED] = s.gifEnabled
        this[Keys.SECOND_SCREEN_ENABLED] = s.secondScreenEnabled
        this[Keys.SECOND_SCREEN_MODE] = s.secondScreenMode.storageValue
        this[Keys.SHOW_LOGS] = s.showLogs
        this[Keys.PURE_BLACK] = s.pureBlack
        this[Keys.SOUND_ENABLED] = s.soundEnabled
        this[Keys.NOTIFICATIONS_ENABLED] = s.notificationsEnabled
        this[Keys.SONIC_UNLOCKED] = s.sonicUnlocked
        this[Keys.GN_HINT_DISMISSED] = s.gameNativeHintDismissed
        this[Keys.RECENT_SEARCHES] = encodeRecentSearches(s.recentSearches)
        this[Keys.HAPTICS_ENABLED] = s.hapticsEnabled
        this[Keys.REDUCE_DYNAMIC_BLUR] = s.reduceDynamicBlur
        this[Keys.COMMUNITY_ENABLED] = s.communityEnabled
        this[Keys.AUTO_CHECK_UPDATES] = s.autoCheckUpdates
        this[Keys.NOTIFY_UPDATES] = s.notifyUpdates
    }

    /** Normaliza os valores e mantém `themeMode`/`dynamicColor` coerentes. */
    private fun normalizeSettings(s: AppSettings): AppSettings {
        val themeFromField = normalizeThemeMode(s.themeMode)
        val effectiveTheme = when {
            s.dynamicColor && themeFromField == AppSettings.THEME_MODE_ACCELA -> AppSettings.THEME_MODE_DYNAMIC
            !s.dynamicColor && themeFromField == AppSettings.THEME_MODE_DYNAMIC -> AppSettings.THEME_MODE_ACCELA
            else -> themeFromField
        }
        return s.copy(
            hubcapApiKey = normalizeApiKey(s.hubcapApiKey),
            destination = normalizeDestination(s.destination),
            maxDownloads = s.maxDownloads.coerceIn(AppSettings.MIN_MAX_DOWNLOADS, AppSettings.MAX_MAX_DOWNLOADS),
            accentColor = normalizeAccentColor(s.accentColor),
            themeMode = effectiveTheme,
            dynamicColor = effectiveTheme == AppSettings.THEME_MODE_DYNAMIC,
            recentSearches = sanitizeRecentSearches(s.recentSearches),
        )
    }

    private fun encodeRecentSearches(searches: List<String>): String =
        sanitizeRecentSearches(searches).joinToString(RECENT_SEARCH_SEPARATOR.toString())

    private fun decodeRecentSearches(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val parts = if (text.contains(RECENT_SEARCH_SEPARATOR)) {
            text.split(RECENT_SEARCH_SEPARATOR)
        } else {
            text.split(RECENT_SEARCH_SEPARATOR_ALT)
        }
        return sanitizeRecentSearches(parts)
    }
}

/** Leitura tolerante de uma chave: tipo errado/corrompido → default (nunca lança). */
private fun <T> Preferences.safeGet(key: Preferences.Key<T>, default: T): T =
    runCatching { this[key] }.getOrNull() ?: default
