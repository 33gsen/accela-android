package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.util.StoragePaths

import java.util.Locale

/**
 * Modo da segunda tela / Palco ACCELA (Ajustes → Palco).
 *  - [AUTO]: o Palco segue o estado do app (Home/Biblioteca/Depots/Processando/Erro).
 *  - Fixos: fixam o Palco num quadro (Idle, Processando ou Biblioteca).
 */
enum class SecondScreenMode(
    val storageValue: String,
    private val labelEn: String,
    private val labelPt: String,
) {
    AUTO("auto", "Automatic", "Automático"),
    FIXED_IDLE("fixed_idle", "Fixed: Idle", "Fixo: Idle"),
    FIXED_PROCESSING("fixed_processing", "Fixed: Processing", "Fixo: Processando"),
    FIXED_LIBRARY("fixed_library", "Fixed: Library", "Fixo: Biblioteca"),
    ;

    /** Localized label (getter so it follows the current UI language). */
    val label: String get() = tr(labelEn, labelPt)

    val isFixed: Boolean get() = this != AUTO

    companion object {
        /** Aceita tanto o `storageValue` ("auto"/"fixed_idle") quanto o nome do enum ("AUTO"/"FIXED_IDLE"). */
        fun fromStorage(value: String?): SecondScreenMode {
            val raw = value?.trim().orEmpty().lowercase(Locale.ROOT)
            if (raw.isEmpty()) return AUTO
            entries.firstOrNull { it.storageValue == raw || it.name.lowercase(Locale.ROOT) == raw }?.let { return it }
            return when (raw) {
                "automatic", "automático", "automatico" -> AUTO
                "fixed", "fixo", "idle", "fixed_idle", "fixedidle" -> FIXED_IDLE
                "processing", "processando", "fixed_processing", "fixedprocessing" -> FIXED_PROCESSING
                "library", "biblioteca", "fixed_library", "fixedlibrary" -> FIXED_LIBRARY
                else -> AUTO
            }
        }
    }
}

/**
 * Preferências do app (persistidas em DataStore Preferences por [SettingsStore]).
 *
 * Defaults do AYN Thor (documentados em README-DATA.md):
 *  - destino `/sdcard/Games/Pc`; maxDownloads 16; Goldberg automático e Steamless ligados;
 *  - 2ª tela **desligada por padrão** (opt-in; o usuário liga em Ajustes → Palco);
 *  - tema ACCELA (dynamicColor=false, accentColor `#C06C84`, preto puro);
 *  - GIFs ligados; logs visíveis; som desligado; notificações ligadas.
 *
 * A API key nunca aparece em `toString()` (mascarada por [maskedApiKey]).
 */
data class AppSettings(
    val hubcapApiKey: String = "",
    val destination: String = StoragePaths.defaultDestination(),
    val maxDownloads: Int = DEFAULT_MAX_DOWNLOADS,
    val autoApplyGoldberg: Boolean = true,
    val runSteamless: Boolean = true,
    val autoSkipSingleChoice: Boolean = true,
    /** Material You (wallpaper). Mantido em sincronia com [themeMode] (`"dynamic"`). */
    val dynamicColor: Boolean = false,
    val accentColor: String = DEFAULT_ACCENT_COLOR,
    val gifEnabled: Boolean = true,
    /** 2ª tela (Palco) — opt-in: default `false`. */
    val secondScreenEnabled: Boolean = false,
    val secondScreenMode: SecondScreenMode = SecondScreenMode.AUTO,
    val showLogs: Boolean = true,
    /** Mantém fundo `#000000` mesmo com Material You / temas alternativos. */
    val pureBlack: Boolean = true,
    /** `"accela"` | `"dynamic"` | `"sonic"` (espelha o `themeMode` da UI). */
    val themeMode: String = THEME_MODE_ACCELA,
    val soundEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val sonicUnlocked: Boolean = false,
    /** "Não mostrar de novo" do diálogo instrutivo do GameNative. */
    val gameNativeHintDismissed: Boolean = false,
    /** Últimas buscas do Hubcap, mais recente primeiro (máx. 10). */
    val recentSearches: List<String> = emptyList(),
    /** Haptics suaves em botões/dock/switches (default ligado; o sistema ainda pode desligar). */
    val hapticsEnabled: Boolean = true,
    /** Desliga o blur dinâmico (dock de vidro fosco) → superfície tonal opaca. Default desligado. */
    val reduceDynamicBlur: Boolean = false,
    /** Dados da comunidade (EmuReady): desligado = nenhuma requisição. Default ligado. */
    val communityEnabled: Boolean = true,
    /** Procura uma versão nova do ACCELA ao abrir o app (no máx. 1×/dia). Default ligado. */
    val autoCheckUpdates: Boolean = true,
    /** Uma notificação discreta por versão nova. Default ligado. */
    val notifyUpdates: Boolean = true,
) {
    val hasApiKey: Boolean get() = hubcapApiKey.isNotBlank()

    /** API key mascarada para exibição (nunca a key completa). */
    val maskedApiKey: String get() = maskApiKey(hubcapApiKey)

    /** Alias de compatibilidade com `ui.state.AppSettings.maskedKey()`. */
    fun maskedKey(): String = maskedApiKey

    val isDynamicTheme: Boolean get() = dynamicColor || themeMode == THEME_MODE_DYNAMIC

    /** Nunca vaza a API key em logs/toString(). */
    override fun toString(): String =
        "AppSettings(hubcapApiKey=${maskedApiKey}, destination=$destination, maxDownloads=$maxDownloads, " +
            "autoApplyGoldberg=$autoApplyGoldberg, runSteamless=$runSteamless, autoSkipSingleChoice=$autoSkipSingleChoice, " +
            "dynamicColor=$dynamicColor, themeMode=$themeMode, accentColor=$accentColor, gifEnabled=$gifEnabled, " +
            "secondScreenEnabled=$secondScreenEnabled, secondScreenMode=$secondScreenMode, showLogs=$showLogs, " +
            "pureBlack=$pureBlack, soundEnabled=$soundEnabled, notificationsEnabled=$notificationsEnabled, " +
            "sonicUnlocked=$sonicUnlocked, gameNativeHintDismissed=$gameNativeHintDismissed, " +
            "recentSearches=$recentSearches, hapticsEnabled=$hapticsEnabled, reduceDynamicBlur=$reduceDynamicBlur, " +
            "communityEnabled=$communityEnabled, autoCheckUpdates=$autoCheckUpdates, notifyUpdates=$notifyUpdates)"

    companion object {
        val DEFAULT_DESTINATION: String get() = StoragePaths.defaultDestination()
        const val DEFAULT_MAX_DOWNLOADS: Int = 16
        const val MIN_MAX_DOWNLOADS: Int = 1
        const val MAX_MAX_DOWNLOADS: Int = 255
        const val DEFAULT_ACCENT_COLOR: String = "#C06C84"
        const val THEME_MODE_ACCELA: String = "accela"
        const val THEME_MODE_DYNAMIC: String = "dynamic"
        const val THEME_MODE_SONIC: String = "sonic"
        val THEME_MODES: Set<String> = setOf(THEME_MODE_ACCELA, THEME_MODE_DYNAMIC, THEME_MODE_SONIC)
        const val MAX_RECENT_SEARCHES: Int = 10
    }
}

/** Normaliza tema: desconhecido → `"accela"`. */
fun normalizeThemeMode(raw: String?): String {
    return themeModeOrNull(raw) ?: AppSettings.THEME_MODE_ACCELA
}

/** Tema normalizado ou `null` se vazio/desconhecido (usado na migração de `dynamic_color`). */
internal fun themeModeOrNull(raw: String?): String? {
    val value = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
    return value.takeIf { it in AppSettings.THEME_MODES }
}

/** Normaliza caminho destino: absoluto, sem barra final; vazio → destino padrão do aparelho. */
fun normalizeDestination(raw: String?): String = StoragePaths.normalize(raw)

/** Normaliza cor de acento hex (`#RRGGBB`); inválida → default `#C06C84`. */
fun normalizeAccentColor(raw: String?): String {
    var value = raw?.trim().orEmpty()
    if (value.isEmpty()) return AppSettings.DEFAULT_ACCENT_COLOR
    if (!value.startsWith("#")) value = "#$value"
    return if (HEX_COLOR_REGEX.matches(value)) value.uppercase(Locale.ROOT) else AppSettings.DEFAULT_ACCENT_COLOR
}

private val HEX_COLOR_REGEX = Regex("""#[0-9a-fA-F]{6}""")

/** Sanitiza a lista de buscas recentes: sem brancos, sem duplicatas (case-insensitive), máx. 10. */
fun sanitizeRecentSearches(searches: List<String>): List<String> {
    val result = ArrayList<String>()
    val seen = HashSet<String>()
    for (item in searches) {
        val clean = item.replace('\u001F', ' ').replace('\n', ' ').trim()
        if (clean.isEmpty()) continue
        if (!seen.add(clean.lowercase(Locale.ROOT))) continue
        result += clean
        if (result.size >= AppSettings.MAX_RECENT_SEARCHES) break
    }
    return result
}
