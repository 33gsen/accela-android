package com.tachibanalabs.accela.ui.runner

import com.tachibanalabs.accela.data.runner.InstalledRunner
import com.tachibanalabs.accela.data.runner.RunnerBuild
import com.tachibanalabs.accela.data.runner.RunnerKind
import com.tachibanalabs.accela.data.runner.RunnerReadiness
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.RunnerGuide
import com.tachibanalabs.accela.ui.state.RunnerRow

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
        names.isEmpty() -> tr("To play it, install GameNative.", "Para jogar, instale o GameNative.")
        names.size == 1 -> tr("Open it in ${names[0]} to play.", "Abra no ${names[0]} para jogar.")
        else -> tr("Choose which app to open it in.", "Escolha em qual app abrir.")
    }
    return "$done $next"
}

/** Under a runner in the list. */
internal fun runnerLine(row: RunnerRow): String = when {
    row.runner.kind.recommended -> tr("Recommended. ${readinessLine(row.readiness)}", "Recomendado. ${readinessLine(row.readiness)}")
    row.runner.kind.experimental -> tr("Experimental. Many games don't work there", "Experimental. Muitos jogos não funcionam nele")
    else -> readinessLine(row.readiness)
}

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
        RunnerKind.DROIDDECK -> droidDeckText(name)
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
    if (!runner.needsGameId) {
        return RunnerGuideText(
            title = tr("Play in $name", "Jogar no $name"),
            intro = appOnlyIntro(runner),
            steps = listOf(
                tr("Add the game to $name's library. Its files are in the folder below.", "Adicione o jogo à biblioteca do $name. Os arquivos estão na pasta abaixo."),
                tr("Start the game from $name.", "Inicie o jogo pelo $name."),
            ),
        )
    }
    val banner = runner.build == RunnerBuild.BANNERHUB
    val copy = if (banner) {
        tr("In the game's ⋮ menu, open Banner Tools, then Show Game ID, and tap Copy.", "No menu ⋮ do jogo, abra Banner Tools, depois Show Game ID, e toque em Copy.")
    } else {
        tr("Open the game's View Details and tap Copy, next to its ID.", "Abra o View Details do jogo e toque em Copy, ao lado do ID dele.")
    }
    val paste = tr("Come back here and tap ${pasteId()}.", "Volte aqui e toque em ${pasteId()}.")
    return if (readiness == RunnerReadiness.READY) {
        RunnerGuideText(
            title = tr("Play in $name", "Jogar no $name"),
            intro = tr("ACCELA has the game's ID in $name, so it opens the game directly.", "O ACCELA tem o ID do jogo no $name, então abre o jogo direto."),
            stepsTitle = tr("If you added the game there again", "Se você adicionou o jogo lá de novo"),
            steps = listOf(copy, paste),
        )
    } else {
        RunnerGuideText(
            title = tr("Add the game to $name", "Adicione o jogo ao $name"),
            intro = tr("You only do this once. Then ACCELA opens the game directly.", "Você só faz isso uma vez. Depois, o ACCELA abre o jogo direto."),
            steps = listOf(
                if (banner) tr("In $name, import the game's .exe file from the folder below.", "No $name, importe o arquivo .exe do jogo, que está na pasta abaixo.")
                else tr("In $name, tap Import PC games and pick the game's .exe file in the folder below.", "No $name, toque em Import PC games e escolha o arquivo .exe do jogo na pasta abaixo."),
                copy,
                paste,
            ),
        )
    }
}

internal fun pasteId(): String = tr("Paste ID", "Colar ID")

/** The clipboard held something else. */
internal fun badIdNote(name: String): String = tr(
    "What you copied isn't a game ID from $name. Copy it there and try again.",
    "O que você copiou não é um ID de jogo do $name. Copie por lá e tente de novo.",
)

/** Shown every time before DroidDeck opens a game. */
private fun droidDeckText(name: String) = RunnerGuideText(
    title = tr("$name is experimental", "O $name é experimental"),
    intro = tr(
        "A game only works there if it runs as a custom game, and it doesn't always. For any PC game, we strongly recommend GameNative.",
        "Um jogo só funciona nele se rodar como jogo customizado, e nem sempre roda. Para qualquer jogo de PC, recomendamos fortemente o GameNative.",
    ),
    stepsTitle = tr("To try it in $name", "Para tentar no $name"),
    steps = listOf(
        tr("In $name's Library, open Custom games and tap Add game.", "Na Library do $name, abra Custom games e toque em Add game."),
        tr("Go to the folder below and pick the game's .exe file.", "Entre na pasta abaixo e escolha o arquivo .exe do jogo."),
        tr(
            "On the game's Launch tab, open Settings and turn on Start without Steam. Otherwise it asks for a Steam account.",
            "Na aba Launch do jogo, abra Settings e ligue Start without Steam. Sem isso, ele pede uma conta Steam.",
        ),
        tr("Come back here and open the game.", "Volte aqui e abra o jogo."),
    ),
)

/** The button that leaves for an experimental runner in spite of the warning. */
internal fun openAnyway(): String = tr("Open anyway", "Abrir mesmo assim")

internal fun useRecommended(name: String): String = tr("Use $name", "Usar o $name")

internal const val GAMENATIVE_SITE = "https://gamenative.app"

internal fun getGameNative(): String = tr("Get GameNative", "Baixar o GameNative")

private fun appOnlyIntro(runner: InstalledRunner): String {
    val name = runner.name
    return when {
        runner.build == RunnerBuild.GAMEHUB -> tr("ACCELA can open $name, but can't start a game in it.", "O ACCELA abre o $name, mas não consegue iniciar um jogo nele.")
        else -> tr("ACCELA can open this version of $name, but can't start a game in it.", "O ACCELA abre esta versão do $name, mas não consegue iniciar um jogo nela.")
    }
}

/** Under every guide that asks the user to add the game. */
internal fun handsOffNote(name: String): String =
    tr("ACCELA doesn't change anything inside $name.", "O ACCELA não muda nada dentro do $name.")

internal fun noRunnerTitle(): String = tr("You need an app to play", "Falta um app para jogar")

internal fun noRunnerText(): String = tr(
    "ACCELA downloads the game, and another app runs it. We recommend GameNative: install it and come back here. GameHub works too, and DroidDeck is experimental.",
    "O ACCELA baixa o jogo, mas quem roda é outro app. Recomendamos o GameNative: instale e volte aqui. O GameHub também serve, e o DroidDeck é experimental.",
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
