package com.tachibanalabs.accela.ui.components

/**
 * M3E labels are sentence case. Legacy call sites pass ALL-CAPS overline strings
 * (`"LAST JOB"`, `"ART & REFERENCES"`); this turns them into `"Last job"` / `"Art & references"`
 * while keeping real acronyms/brands intact. Mixed-case input is returned untouched.
 */
object LabelCase {
    private val keep = setOf(
        "API", "ACCELA", "GIF", "GIFS", "ID", "URL", "OK", "DLC", "OST", "UI", "PT-BR", "EN", "GPL",
        "IME", "OS", "CPU", "GPU", "RAM", "SD", "USB", "HLS", "ZIP", "PC", "ROOT", "NAVI",
    )
    private val capitalized = mapOf("HUBCAP" to "Hubcap", "STEAM" to "Steam", "LAIN" to "Lain", "WIRED" to "Wired", "THOR" to "Thor", "GAMENATIVE" to "GameNative", "MORRENUS" to "Morrenus")

    fun sentence(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return text
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty() || letters.any { it.isLowerCase() }) return text
        val words = text.split(' ')
        return words.mapIndexed { index, word ->
            val bare = word.trim { !it.isLetterOrDigit() && it != '-' }
            when {
                bare.uppercase() in keep -> word
                capitalized.containsKey(bare.uppercase()) -> word.replace(bare, capitalized.getValue(bare.uppercase()))
                index == 0 -> word.lowercase().replaceFirstChar { it.titlecase() }
                else -> word.lowercase()
            }
        }.joinToString(" ")
    }
}
