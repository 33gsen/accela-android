package com.tachibanalabs.accela.ui.i18n

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Tiny in-app i18n layer for ACCELA.
 *
 * - English is the **default** (even on a pt-BR device); Portuguese (Brasil) is an explicit option
 *   in Settings.
 * - Strings are written inline as `tr("English", "Português")`. Using a Compose state means every
 *   `tr(...)` call inside a composable recomposes immediately when the language changes; calls from
 *   non-composable code (controller, service, notifications) read the same current value.
 * - The choice is stored in SharedPreferences (`accela_ui/language`), so it survives restarts
 *   without touching the DataStore schema.
 */
enum class AppLanguage(val tag: String, val nativeLabel: String) {
    EN("en", "English"),
    PT_BR("pt-BR", "Português (Brasil)"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) || it.name.equals(tag, ignoreCase = true) }
                ?: EN
    }
}

object AppText {
    private const val PREFS = "accela_ui"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_LANGUAGE_TOUCHED = "language_touched"

    /** Current UI language. Default is English. */
    var language: AppLanguage by mutableStateOf(AppLanguage.EN)
        private set

    /** True once the user explicitly picked a language (used to tell "default" from "chosen"). */
    var languageChosen: Boolean by mutableStateOf(false)
        private set

    fun init(context: Context) {
        val prefs = runCatching { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
        if (prefs != null) {
            language = AppLanguage.fromTag(prefs.getString(KEY_LANGUAGE, AppLanguage.EN.tag))
            languageChosen = prefs.getBoolean(KEY_LANGUAGE_TOUCHED, false)
        }
    }

    fun setLanguage(context: Context, lang: AppLanguage) {
        language = lang
        languageChosen = true
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, lang.tag)
                .putBoolean(KEY_LANGUAGE_TOUCHED, true)
                .apply()
        }
    }

    /** Test-only hook (no Context needed) so JVM unit tests can assert the PT_BR branch. */
    internal fun setLanguageForTest(lang: AppLanguage) {
        language = lang
        languageChosen = true
    }

    fun t(en: String, pt: String): String = if (language == AppLanguage.PT_BR) pt else en
}

/**
 * Bilingual text helper: `tr("Download zip", "Baixar zip")`.
 * English is the default; Portuguese is returned only when the user chose it.
 */
fun tr(en: String, pt: String): String = AppText.t(en, pt)

/**
 * A sentence kept in both languages. For text that is stored and shown later (an error in the state):
 * a plain `tr(...)` there would stay in the language of the moment it happened.
 */
data class Phrase(val en: String, val pt: String) {
    val text: String get() = tr(en, pt)
}

/** Localized text with placeholders, e.g. `trf("%d games", "%d jogos", count)` — keep it simple. */
fun trPick(en: String, pt: String): String = AppText.t(en, pt)
