package com.tachibanalabs.accela.ui.ports

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.ports.CONSOLES
import com.tachibanalabs.accela.data.ports.PortFiles
import com.tachibanalabs.accela.data.ports.PortHandover
import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.PortStage
import com.tachibanalabs.accela.ui.state.PortStep
import com.tachibanalabs.accela.ui.state.PortWork
import com.tachibanalabs.accela.util.StoragePaths
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Texts of the Android versions (JVM-tested). Written for someone who opened ACCELA for the first time today. */
internal object PortCopy {
    fun pcSentence(): String = tr("Opens through a PC game app, such as GameNative.", "Abre por um app de jogos de PC, como o GameNative.")

    fun versions(count: Int): String = tr("$count versions", "$count versões")

    /** What ACCELA can't take care of; null when the version is complete. */
    fun notice(version: PortVersion): String? = version.also?.let { tr(it.en, it.pt) } ?: when (version.need) {
        PortNeed.OWN -> {
            val copy = copyName(version.copy)
            val needed =
                if (version.isConsole) tr("You need your own $copy ROM. ACCELA doesn't have it.", "Você precisa da sua própria ROM de $copy. O ACCELA não tem.")
                else tr("You also need your own $copy copy of the game. ACCELA doesn't have it.", "Você também precisa da sua própria cópia do jogo ($copy). O ACCELA não tem.")
            listOfNotNull(needed, version.wants?.let { tr("It asks for: ${it.en}.", "Ela pede: ${it.pt}.") }).joinToString(" ")
        }
        PortNeed.ACCOUNT -> tr(
            "This one only takes the game from your own Steam account, not from ACCELA.",
            "Esta só aceita o jogo pela sua conta da Steam, não pelo ACCELA.",
        )
        PortNeed.PAGE -> tr("It needs a few steps of its own. Its page explains them.", "Ela tem alguns passos próprios. A página dela explica.")
        PortNeed.GAME -> if (version.take?.how == PortHandover.HAND) {
            tr("You'll have to copy the game's files yourself: Android doesn't let ACCELA do it.", "Você vai precisar copiar os arquivos do jogo: o Android não deixa o ACCELA fazer isso.")
        } else {
            null
        }
        PortNeed.NOTHING -> null
    }

    /** Which copy of the game this version is made for, said the way people call it. */
    fun needs(version: PortVersion): String = when (version.need) {
        PortNeed.GAME -> when (version.system) {
            GameSystem.WINDOWS -> tr("Windows version", "Versão de Windows")
            GameSystem.LINUX -> tr("Linux version", "Versão de Linux")
            GameSystem.MAC -> tr("Mac version", "Versão de Mac")
        }
        PortNeed.OWN -> copyName(version.copy).let { copy ->
            when {
                version.isConsole -> tr("$copy ROM", "ROM de $copy")
                version.copy == "mobile" -> tr("Phone version", "Versão de celular")
                else -> tr("$copy version", "Versão $copy")
            }
        }
        PortNeed.ACCOUNT -> tr("Steam account", "Conta da Steam")
        PortNeed.PAGE -> tr("Steps on its page", "Passos na página dela")
        PortNeed.NOTHING -> tr("Only the app", "Só o app")
    }

    /** "Made from the Windows version": the page says it too, for a game with a single Android version. */
    private fun madeFrom(version: PortVersion): String? = when (version.need) {
        PortNeed.GAME -> when (version.system) {
            GameSystem.WINDOWS -> tr("Uses the Windows version.", "Usa a versão de Windows.")
            GameSystem.LINUX -> tr("Uses the Linux version.", "Usa a versão de Linux.")
            GameSystem.MAC -> tr("Uses the Mac version.", "Usa a versão de Mac.")
        }
        else -> null
    }

    /** The line under the button. */
    fun caption(port: PortView): String = when (port.step) {
        is PortStep.Get -> notice(port.version)
            ?: listOfNotNull(madeFrom(port.version), tr("Opens like any other app.", "Abre como qualquer outro app.")).joinToString(" ")
        is PortStep.Working -> notice(port.version) ?: tr("Opens like any other app.", "Abre como qualquer outro app.")
        PortStep.Install -> tr("Everything is here. Android will ask you to confirm.", "Está tudo aqui. O Android vai pedir a sua confirmação.")
        PortStep.Replace -> tr(
            "You have another build of ${port.version.name}, and Android keeps only one. Remove it to install this one.",
            "Você tem outra versão do ${port.version.name}, e o Android só aceita uma. Remova para instalar esta.",
        )
        PortStep.Open -> firstOpen(port)
    }

    /** What the app will ask for the first time it opens. */
    fun firstOpen(port: PortView): String {
        val version = port.version
        val take = version.take
        val folder = port.folder
        if (version.need != PortNeed.GAME || take == null || folder == null) {
            return notice(version) ?: tr("Opens like any other app.", "Abre como qualquer outro app.")
        }
        val how = when (take.how) {
            PortHandover.FILE -> choose(take.what.first())
            PortHandover.ZIP -> choose(PortFiles.zipOf(File(folder)).name)
            PortHandover.FOLDER -> trail(folder, take.inside).let {
                tr("The first time, it asks where the game is. Choose $it.", "Na primeira vez, ele pergunta onde está o jogo. Escolha $it.")
            }
            PortHandover.PLACE -> tr("The game's files are already in place.", "Os arquivos do jogo já estão no lugar.")
            PortHandover.HAND -> {
                val from = trail(folder, null)
                val to = take.to?.split('/')?.joinToString(SEPARATOR)
                if (to == null) {
                    tr("First, copy the files from $from as its page explains.", "Antes, copie os arquivos de $from como a página dela explica.")
                } else {
                    tr("First, copy the files from $from to $to.", "Antes, copie os arquivos de $from para $to.")
                }
            }
        }
        return listOfNotNull(how, version.also?.let { tr(it.en, it.pt) }).joinToString(" ")
    }

    private fun choose(file: String) = tr(
        "The first time, add the game there: choose $file, under ACCELA.",
        "Na primeira vez, adicione o jogo lá: escolha $file, em ACCELA.",
    )

    /** "Games › ACCELA › Hollow Knight (Linux)": what a folder picker shows, one tap after the other. */
    private fun trail(folder: String, inside: String?): String =
        (StoragePaths.displayPath(folder).removePrefix("/sdcard/").removePrefix("/storage/").split('/') + inside?.split('/').orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(SEPARATOR)

    /** On the button, which cuts anything long. */
    fun working(work: PortWork): String {
        val done = work.fraction?.let { " · ${(it * 100).roundToInt()}%" }.orEmpty()
        return when (work.stage) {
            PortStage.FETCHING -> tr("Downloading", "Baixando") + done
            PortStage.PREPARING -> tr("Preparing", "Preparando") + done
        }
    }

    /** The same where there is no button to say it. */
    fun doing(stage: PortStage): String = when (stage) {
        PortStage.FETCHING -> tr("Downloading the Android version…", "Baixando a versão para Android…")
        PortStage.PREPARING -> tr("Getting the game's files ready…", "Preparando os arquivos do jogo…")
    }

    /** For the build Android has to remove first. The line under the button says why. */
    fun replace(): String = tr("Remove the other", "Remover a outra")

    /** The one line that tells a version from the others. */
    fun line(version: PortVersion): String {
        val own = version.line?.let { tr(it.en, it.pt) }
        val screens = if (version.twoScreens) tr("Uses both screens", "Usa as duas telas") else null
        return own ?: screens ?: tr("By ${version.by}", "Por ${version.by}")
    }

    fun badges(port: PortView, twoScreens: Boolean): String? = listOfNotNull(
        when {
            !port.best -> null
            twoScreens -> tr("Best for your device", "Melhor para o seu aparelho")
            else -> tr("Best for your phone", "Melhor para o seu celular")
        },
        if (port.popular) tr("Most popular", "Mais popular") else null,
    ).joinToString(" · ").ifBlank { null }

    /** 138318 → "138K". Exact numbers say nothing here. */
    fun count(n: Long): String {
        val locale = if (AppText.language == AppLanguage.PT_BR) Locale("pt", "BR") else Locale.US
        fun short(value: Double, unit: String) =
            (if (value < 10 && (value * 10).toInt() % 10 != 0) String.format(locale, "%.1f", (value * 10).toInt() / 10.0) else value.toInt().toString()) + unit
        return when {
            n >= 1_000_000 -> short(n / 1_000_000.0, tr("M", " mi"))
            n >= 1_000 -> short(n / 1_000.0, tr("K", " mil"))
            else -> n.toString()
        }
    }

    private fun copyName(raw: String?): String = if (raw == "mobile") tr("phone", "celular") else CONSOLES[raw] ?: raw.orEmpty()

    private const val SEPARATOR = " › "
}
