package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.EngineCopy

/* Companion formatting + localized engine details (shared by every moment). */

internal fun fmtBytes(bytes: Long): String = com.tachibanalabs.accela.data.formatBytes(bytes)

internal fun fmtSpeed(bps: Long): String = if (bps <= 0L) "0 B/s" else com.tachibanalabs.accela.data.formatSpeed(bps)

internal fun formatDuration(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m ${s % 60}s"
        else -> "${s / 3600}h ${(s % 3600) / 60}m"
    }
}

internal fun phaseLabel(phase: PalcoPhase): String = when (phase) {
    PalcoPhase.ZIP -> tr("Reading zip", "Lendo zip")
    PalcoPhase.DEPOTS -> tr("Downloading", "Baixando")
    PalcoPhase.STEAMLESS -> tr("Preparation", "Preparação")
    PalcoPhase.GOLDBERG -> tr("Compatibility", "Compatibilidade")
    PalcoPhase.DONE -> tr("Finishing", "Finalizando")
}

/** Phase of a job: an update is "updating" while it downloads; the other steps are the same work. */
internal fun jobPhaseLabel(phase: PalcoPhase, update: Boolean): String =
    if (update && phase == PalcoPhase.DEPOTS) tr("Updating", "Atualizando") else phaseLabel(phase)

internal fun localizeDetail(detail: String?): String? {
    if (detail.isNullOrBlank()) return null
    Regex("^Conteúdo (\\d+) de (\\d+)$").find(detail)?.let { m ->
        return EngineCopy.contentProgress(m.groupValues[1].toInt(), m.groupValues[2].toInt())
    }
    val map = listOf(
        Regex("^Conectando ao servidor(.*)$") to tr("Connecting to the server", "Conectando ao servidor"),
        Regex("^Iniciando a sessão(.*)$") to tr("Starting the session", "Iniciando a sessão"),
        Regex("^Obtendo dados do jogo(.*)$") to tr("Fetching game data", "Obtendo dados do jogo"),
        Regex("^Lendo o zip(.*)$") to tr("Reading the zip", "Lendo o zip"),
        Regex("^Lendo a lista de arquivos(.*)$") to tr("Reading the file list", "Lendo a lista de arquivos"),
        Regex("^Preparando arquivos(.*)$") to tr("Preparing files", "Preparando arquivos"),
        // Before the generic "Baixando", which would also swallow this one.
        Regex("^Baixando conteúdo(.*)$") to tr("Downloading content", "Baixando conteúdo"),
        Regex("^Baixando(.*)$") to tr("Downloading", "Baixando"),
        Regex("^Preparando o jogo(.*)$") to tr("Preparing the game", "Preparando o jogo"),
        Regex("^Aplicando compatibilidade(.*)$") to tr("Applying compatibility", "Aplicando compatibilidade"),
        Regex("^Finalizando(.*)$") to tr("Finishing", "Finalizando"),
    )
    for ((regex, replacement) in map) {
        val match = regex.find(detail) ?: continue
        val suffix = match.groupValues.getOrNull(1).orEmpty()
        return replacement + suffix
    }
    return detail
}
