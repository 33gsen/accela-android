package com.tachibanalabs.accela.ui.stage

/** Two-letter monogram for a game name (cover placeholders). */
internal fun monogramFor(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val letters = when {
        words.size >= 2 -> words.take(2).map { it.first() }
        words.isNotEmpty() -> words.first().filter { it.isLetterOrDigit() }.take(2).toList()
        else -> emptyList()
    }
    return letters.joinToString("").uppercase().ifBlank { "AC" }
}
