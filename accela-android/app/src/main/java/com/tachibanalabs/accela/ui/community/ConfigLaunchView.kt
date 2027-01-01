package com.tachibanalabs.accela.ui.community

import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.GameNativeConfigFile
import com.tachibanalabs.accela.data.community.CommunityReport
import com.tachibanalabs.accela.ui.i18n.tr

/** Texts of "Use this config" (JVM-tested). */

/** Null = nothing in the way: the button is there, or the game isn't here and has no use for it. */
internal fun blockReason(block: ConfigLaunchBlock): String? = when (block) {
    ConfigLaunchBlock.NOT_IN_LIBRARY, ConfigLaunchBlock.NOT_REGISTERED -> null
    ConfigLaunchBlock.NOT_INSTALLED -> tr("GameNative is not installed", "GameNative não está instalado")
    ConfigLaunchBlock.UNSUPPORTED_VERSION -> tr("Update GameNative to use configs", "Atualize o GameNative para usar configs")
}

/** Null = it opened. */
internal fun launchError(result: ConfigLaunchResult): String? = when (result) {
    ConfigLaunchResult.Opened -> null
    ConfigLaunchResult.NotInstalled -> blockReason(ConfigLaunchBlock.NOT_INSTALLED)
    ConfigLaunchResult.UnsupportedVersion -> blockReason(ConfigLaunchBlock.UNSUPPORTED_VERSION)
    ConfigLaunchResult.Failed -> tr(
        "Couldn't get this config ready. You can still copy it.",
        "Não deu para preparar esta config. Você ainda pode copiá-la.",
    )
}

/** "Galaxy S25+ · Snapdragon 8 Elite · GameNative 1.4.2 · Perfect". */
internal fun reportIdentity(report: CommunityReport): String =
    listOf(reportDeviceLine(report), runnerLine(report), rankLabel(report.rank, report.label)).filter { it.isNotBlank() }.joinToString(" · ")

internal fun configExplanation(): String = tr(
    "ACCELA gets the config ready, and you choose it in GameNative. It takes the place of the settings this game has there.",
    "O ACCELA deixa a config pronta, e você escolhe ela no GameNative. Ela entra no lugar dos ajustes que o jogo tem por lá.",
)

/** What to do in GameNative, in its own words: the app is only in English there. */
internal fun configSteps(game: String, added: Boolean): List<String> = listOfNotNull(
    tr(
        "In GameNative's Library, tap + and choose this game's folder.",
        "Na Biblioteca do GameNative, toque em + e escolha a pasta deste jogo.",
    ).takeIf { !added },
    if (!added) tr("Open the game there and tap the gear.", "Abra o jogo por lá e toque na engrenagem.")
    else tr("In GameNative, open the game and tap the gear.", "No GameNative, abra o jogo e toque na engrenagem."),
    tr("Scroll down and choose Import config.", "Role até o fim e escolha Import config."),
    tr(
        "Pick \"${GameNativeConfigFile.fileName(game)}\", among the recent files.",
        "Escolha \"${GameNativeConfigFile.fileName(game)}\", entre os arquivos recentes.",
    ),
)

/** GameNative offers this itself when the report comes from a device with another chip. */
internal fun configMissingPartsNote(): String = tr(
    "If GameNative says something isn't available, tap Apply anyway to use the rest.",
    "Se o GameNative avisar que falta algo, toque em Apply anyway para usar o resto.",
)

/** Some reports only carry a few settings. */
internal fun incompleteConfigNote(): String = tr(
    "This report only has part of the config, so GameNative can't import it.",
    "Este relato só tem parte da config, então o GameNative não consegue importar.",
)
