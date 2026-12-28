package com.tachibanalabs.accela.ui.runner

import com.tachibanalabs.accela.data.runner.InstalledRunner
import com.tachibanalabs.accela.data.runner.RunnerBuild
import com.tachibanalabs.accela.data.runner.RunnerKind
import com.tachibanalabs.accela.data.runner.RunnerReadiness
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.RunnerGuide

/** Texts of "Open in…" (JVM-tested). [names] are the installed runners; null = not known yet. */

internal fun openLabel(names: List<String>?): String =
    names?.singleOrNull()?.let { tr("Open in $it", "Abrir no $it") } ?: tr("Open in…", "Abrir em…")

/** The second screen can't show the list, so while it is open the button says where it is. */
internal fun stageOpenLabel(names: List<String>?, choosing: Boolean, embedded: Boolean): String =
    if (choosing && !embedded) tr("Choose on the main screen", "Escolha na tela principal") else openLabel(names)

/** What to do with a game that just finished downloading or updating. */
internal fun nextStep(names: List<String>?, updated: Boolean): String {
    val done = if (updated) tr("Same folder, new files.", "Mesma pasta, arquivos novos.") else tr("Installed.", "Instalado.")
    val next = when {
        names == null -> return done
        names.isEmpty() -> tr("To play it, install GameNative, GameHub or DroidDeck.", "Para jogar, instale o GameNative, o GameHub ou o DroidDeck.")
        names.size == 1 -> tr("Open it in ${names[0]} to play.", "Abra no ${names[0]} para jogar.")
        else -> tr("Choose which app to open it in.", "Escolha em qual app abrir.")
    }
    return "$done $next"
}

/** Under a runner in the list. */
internal fun readinessLine(readiness: RunnerReadiness): String = when (readiness) {
    RunnerReadiness.READY -> tr("Opens the game", "Abre o jogo")
    RunnerReadiness.IF_IN_LIBRARY -> tr("Opens the game if it's in the app's library", "Abre o jogo se ele estiver na biblioteca do app")
    RunnerReadiness.NEEDS_ADDING -> tr("The game needs to be added there first", "Antes, o jogo precisa ser adicionado lá")
    RunnerReadiness.APP_ONLY -> tr("Opens the app, and you start the game there", "Abre o app, e você inicia o jogo por lá")
}

internal data class RunnerGuideText(
    val title: String,
    val intro: String,
    /** Says what [steps] are for when they are not simply "how to play this here". */
    val stepsTitle: String? = null,
    val steps: List<String> = emptyList(),
)

internal fun guideText(guide: RunnerGuide): RunnerGuideText {
    val runner = guide.row.runner
    val name = runner.name
    if (guide.failed) {
        return RunnerGuideText(
            title = tr("Couldn't open $name", "Não deu para abrir o $name"),
            intro = tr("Check that the app is still installed and try again.", "Veja se o app ainda está instalado e tente de novo."),
        )
    }
    return when (runner.kind) {
        RunnerKind.GAMENATIVE -> gameNativeText(name, guide.row.readiness)
        RunnerKind.GAMEHUB -> gameHubText(runner, guide.row.readiness)
        RunnerKind.DROIDDECK -> droidDeckText(runner, guide.row.readiness)
    }
}

private fun gameNativeText(name: String, readiness: RunnerReadiness): RunnerGuideText =
    if (readiness == RunnerReadiness.READY) {
        RunnerGuideText(
            title = tr("Play in $name", "Jogar no $name"),
            intro = tr("The game is already in $name, so ACCELA opens it directly.", "O jogo já está no $name, então o ACCELA abre direto."),
        )
    } else {
        RunnerGuideText(
            title = tr("Add the game to $name", "Adicione o jogo ao $name"),
            intro = tr("You only do this once. Then ACCELA opens the game directly.", "Você só faz isso uma vez. Depois, o ACCELA abre o jogo direto."),
            steps = listOf(
                tr("In $name's Library, tap + to add a custom game.", "Na Biblioteca do $name, toque em + para adicionar um jogo customizado."),
                tr("Pick the folder below.", "Escolha a pasta abaixo."),
                tr("If it offers to import or copy the game, you can keep it in the original folder.", "Se ele oferecer importar ou copiar o jogo, você pode manter a pasta original."),
            ),
        )
    }

private fun gameHubText(runner: InstalledRunner, readiness: RunnerReadiness): RunnerGuideText {
    val name = runner.name
    val add = tr("Add the game to $name's library. Its files are in the folder below.", "Adicione o jogo à biblioteca do $name. Os arquivos estão na pasta abaixo.")
    return RunnerGuideText(
        title = tr("Play in $name", "Jogar no $name"),
        intro = if (readiness == RunnerReadiness.IF_IN_LIBRARY) {
            tr("ACCELA can open the game in $name if it's in the app's library.", "O ACCELA abre o jogo no $name se ele estiver na biblioteca do app.")
        } else {
            appOnlyIntro(runner)
        },
        steps = listOf(
            add,
            if (readiness == RunnerReadiness.IF_IN_LIBRARY) {
                tr("Open it from here. If it doesn't start, open it from $name.", "Abra por aqui. Se não iniciar, abra pelo $name.")
            } else {
                tr("Start the game from $name.", "Inicie o jogo pelo $name.")
            },
        ),
    )
}

private fun droidDeckText(runner: InstalledRunner, readiness: RunnerReadiness): RunnerGuideText {
    val name = runner.name
    val asks = readiness == RunnerReadiness.IF_IN_LIBRARY
    return RunnerGuideText(
        title = tr("Play in $name", "Jogar no $name"),
        intro = if (asks) {
            tr(
                "ACCELA opens the copy in $name's Steam library, so the game has to be installed there. It doesn't use the files ACCELA downloaded.",
                "O ACCELA abre a cópia da biblioteca Steam do $name, então o jogo precisa estar instalado lá. Ela não usa os arquivos que o ACCELA baixou.",
            )
        } else {
            appOnlyIntro(runner)
        },
        stepsTitle = if (asks) tr("To play the downloaded files", "Para jogar com os arquivos baixados") else null,
        steps = listOf(
            tr("Add the folder below in $name.", "Adicione a pasta abaixo no $name."),
            tr("Start the game from $name.", "Inicie o jogo pelo $name."),
        ),
    )
}

private fun appOnlyIntro(runner: InstalledRunner): String {
    val name = runner.name
    return when {
        // It takes games by AppID; this game has none.
        runner.opensGames -> tr("This game has no AppID, so ACCELA can't tell $name which game to open.", "Este jogo não tem AppID, então o ACCELA não consegue dizer ao $name qual jogo abrir.")
        runner.build == RunnerBuild.GAMEHUB -> tr("ACCELA can open $name, but can't start a game in it.", "O ACCELA abre o $name, mas não consegue iniciar um jogo nele.")
        else -> tr("ACCELA can open this version of $name, but can't start a game in it.", "O ACCELA abre esta versão do $name, mas não consegue iniciar um jogo nela.")
    }
}

/** Under every guide that asks the user to add the game. */
internal fun handsOffNote(name: String): String =
    tr("ACCELA doesn't change anything inside $name.", "O ACCELA não muda nada dentro do $name.")

internal fun noRunnerTitle(): String = tr("You need an app to play", "Falta um app para jogar")

internal fun noRunnerText(): String = tr(
    "ACCELA downloads the game, and another app runs it. Install GameNative, GameHub or DroidDeck and come back here.",
    "O ACCELA baixa o jogo, mas quem roda é outro app. Instale o GameNative, o GameHub ou o DroidDeck e volte aqui.",
)

/** After a runner was asked for a game it may not have. */
internal fun askedNote(game: String, runner: String): String = tr(
    "If $game doesn't open, it may not be in $runner's library.",
    "Se $game não abrir, talvez não esteja na biblioteca do $runner.",
)

/** For reports of a runner whose settings can't be sent to it. */
internal fun copyByHandNote(runner: String): String = tr(
    "ACCELA can't apply these settings in $runner. Copy them and set them there.",
    "O ACCELA não consegue aplicar estes ajustes no $runner. Copie e configure por lá.",
)
