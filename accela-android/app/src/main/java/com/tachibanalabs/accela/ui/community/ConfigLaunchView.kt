package com.tachibanalabs.accela.ui.community

import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.GameNativeConfigLaunch
import com.tachibanalabs.accela.data.community.CommunityReport
import com.tachibanalabs.accela.ui.i18n.tr

/** Texts of "Open with this config" (JVM-tested). */

/** Null = nothing to say: a game that isn't here has no use for the button. */
internal fun blockReason(block: ConfigLaunchBlock): String? = when (block) {
    ConfigLaunchBlock.NOT_IN_LIBRARY -> null
    ConfigLaunchBlock.NOT_INSTALLED -> tr("GameNative is not installed", "GameNative não está instalado")
    ConfigLaunchBlock.UNSUPPORTED_VERSION -> tr("Update GameNative to open with configs", "Atualize o GameNative para abrir com configs")
    ConfigLaunchBlock.NOT_REGISTERED -> tr("The game needs to be added to GameNative", "O jogo precisa estar registrado no GameNative")
}

/** Null = it opened. */
internal fun launchError(result: ConfigLaunchResult): String? = when (result) {
    ConfigLaunchResult.Opened -> null
    ConfigLaunchResult.NotInstalled -> blockReason(ConfigLaunchBlock.NOT_INSTALLED)
    ConfigLaunchResult.NotRegistered -> blockReason(ConfigLaunchBlock.NOT_REGISTERED)
    ConfigLaunchResult.UnsupportedVersion -> blockReason(ConfigLaunchBlock.UNSUPPORTED_VERSION)
    ConfigLaunchResult.Failed -> tr(
        "Couldn't open GameNative with this config. You can still copy it.",
        "Não deu para abrir o GameNative com esta config. Você ainda pode copiá-la.",
    )
}

/** "Galaxy S25+ · Snapdragon 8 Elite · GameNative 1.4.2 · Perfect". */
internal fun reportIdentity(report: CommunityReport): String =
    listOf(reportDeviceLine(report), runnerLine(report), rankLabel(report.rank, report.label)).filter { it.isNotBlank() }.joinToString(" · ")

internal fun launchExplanation(): String = tr(
    "The game starts in GameNative with this report's configuration. GameNative asks whether to save it when you exit; your current configuration doesn't change unless you confirm. Settings that GameNative doesn't accept on launch are ignored.",
    "O jogo inicia no GameNative com a configuração deste relato. O GameNative pergunta se você quer salvar ao sair; sua configuração atual não muda sem você confirmar. Ajustes que o GameNative não aceita no launch são ignorados.",
)

/** Names what will be left out of this configuration, when something is. */
internal fun ignoredKeysNote(configJson: String): String? =
    GameNativeConfigLaunch.keys(configJson)?.ignored?.takeIf { it.isNotEmpty() }?.sorted()?.let { keys ->
        val names = keys.take(6).joinToString(", ") + if (keys.size > 6) "…" else ""
        tr("Left out of this one: $names", "Ficam de fora desta: $names")
    }
