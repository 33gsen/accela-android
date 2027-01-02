package com.tachibanalabs.accela.ui.protection

import com.tachibanalabs.accela.data.protection.GameProtection
import com.tachibanalabs.accela.ui.i18n.tr

/** Texts about Denuvo and anti-cheats (JVM-tested). For someone who may never have heard of either. */
internal object ProtectionCopy {
    fun sheetTitle(): String = tr("Before you download", "Antes de baixar")

    fun title(p: GameProtection): String = when {
        p.denuvo && p.antiCheat -> tr("This game has Denuvo and an anti-cheat", "Este jogo tem Denuvo e anti-cheat")
        p.denuvo -> tr("This game has Denuvo", "Este jogo tem Denuvo")
        else -> tr("This game has an anti-cheat", "Este jogo tem anti-cheat")
    }

    fun odds(p: GameProtection): String =
        if (onlyOnline(p)) tr("The game may run, but online matches will very likely not work.", "O jogo até pode rodar, mas as chances de as partidas online não funcionarem são altas.")
        else tr("It will very likely not work on Android.", "As chances de ele não funcionar no Android são altas.")

    fun denuvo(): String = tr(
        "A lock the publisher puts on the game against copies. ACCELA can't take it off, and with it the game may not even open.",
        "Uma trava que a produtora põe no jogo contra cópias. O ACCELA não consegue tirar, e com ela o jogo pode nem abrir.",
    )

    fun antiCheatTitle(p: GameProtection): String = tr("Anti-cheat", "Anti-cheat") + p.names.take(NAMES).takeIf { it.isNotEmpty() }?.let { " · ${it.joinToString(", ")}" }.orEmpty()

    fun antiCheat(p: GameProtection): String =
        if (p.onlineOnly) tr("It checks whoever plays online, and usually turns away anyone who isn't on Windows.", "Ele confere quem joga online e costuma barrar quem não está no Windows.")
        else tr("It looks for Windows itself and blocks the game anywhere else. The game may not even open.", "Ele procura o Windows de verdade e bloqueia o jogo fora dele. O jogo pode nem abrir.")

    /** Under the Download button, before anyone taps it. */
    fun line(p: GameProtection): String {
        val what = when {
            p.denuvo && p.antiCheat -> tr("Has Denuvo and an anti-cheat", "Tem Denuvo e anti-cheat")
            p.denuvo -> tr("Has Denuvo", "Tem Denuvo")
            else -> tr("Has an anti-cheat", "Tem anti-cheat")
        }
        return if (onlyOnline(p)) tr("$what: online matches will very likely not work.", "$what: as partidas online provavelmente não vão funcionar.")
        else tr("$what: it will very likely not work.", "$what: provavelmente não vai funcionar.")
    }

    fun goBack(): String = tr("Don't download", "Não baixar")
    fun downloadAnyway(): String = tr("Download anyway", "Baixar mesmo assim")

    /** On the second screen, while the warning or the DLC is open on the first. */
    fun answerAbove(): String = tr("Answer above", "Responda acima")

    private fun onlyOnline(p: GameProtection) = !p.denuvo && p.onlineOnly

    private const val NAMES = 3
}
