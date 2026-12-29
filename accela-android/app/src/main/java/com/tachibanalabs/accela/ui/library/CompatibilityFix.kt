package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.steamAppIdOrNull

/**
 * The manual side of compatibility. Downloads and updates apply it by themselves; this is for games
 * that were in the Library before that, and for undoing it.
 */
internal enum class CompatibilityFix {
    APPLY,
    REMOVE,
    ;

    val label: String
        get() = when (this) {
            APPLY -> tr("Apply fix", "Aplicar correção")
            REMOVE -> tr("Remove fix", "Remover correção")
        }

    val question: String
        get() = when (this) {
            APPLY -> tr("Apply the fix?", "Aplicar a correção?")
            REMOVE -> tr("Remove the fix?", "Remover a correção?")
        }

    val confirm: String
        get() = when (this) {
            APPLY -> tr("Apply", "Aplicar")
            REMOVE -> tr("Remove", "Remover")
        }

    fun explanation(game: String): String = when (this) {
        APPLY -> tr(
            "This swaps the Steam DLL in $game for a compatible one. The original is kept, so you can undo it later.",
            "Isso troca a DLL da Steam de $game por uma compatível. A original fica guardada, então dá para desfazer depois.",
        )
        REMOVE -> tr(
            "This puts the original files of $game back. The game may not open without the fix.",
            "Isso devolve os arquivos originais de $game. O jogo pode não abrir sem a correção.",
        )
    }

    companion object {
        /**
         * What can be done to [game] now, or null. Nothing is offered while its files may be changing:
         * the Library is [working] on a game, an update holds it ([locked]) or a download is running.
         */
        fun offered(game: LibraryGameUi, working: Boolean, locked: Boolean, jobRunning: Boolean): CompatibilityFix? = when {
            working || locked || jobRunning || !game.settled -> null
            game.goldberg -> REMOVE.takeIf { game.fixReversible }
            // The compatible file has to know which game it is.
            game.fixable && steamAppIdOrNull(game.appId) != null -> APPLY
            else -> null
        }
    }
}
