package com.tachibanalabs.accela.ui.stage

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VerifiedUser
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.library.UpdateTone
import com.tachibanalabs.accela.ui.library.label
import com.tachibanalabs.accela.ui.state.formatBuildDate

/*
 * Version and update of the game in focus, in words and tiles (pure, JVM-tested).
 *
 * The header only speaks up when there is something to do: "Update" takes the main spot of the
 * action group and says from which build to which. The rest of the time the version is one calm
 * line, and the numbers wait in the "at a glance" tiles.
 */

/** Action group, status chip and caption while the focus is about an update ([FocusCta.isUpdate]). */
internal fun updateCtaView(cta: FocusCta, version: PalcoGameVersion): FocusCtaView {
    val update = version.update
    val pct = update?.progress?.let(::formatPercent)
    return when (cta) {
        FocusCta.UPDATE_FETCHING -> FocusCtaView(
            label = if (pct != null) tr("Fetching · $pct", "Buscando · $pct") else tr("Preparing", "Preparando"),
            icon = null,
            caption = if (update?.dlc == true) "" else tr("Your game only changes once the update is verified.", "Seu jogo só muda depois que a atualização for conferida."),
            status = FocusStatusView(update?.title.orEmpty(), Icons.Rounded.CloudDownload, FocusStatusView.Tone.BUSY),
        )
        FocusCta.UPDATING -> FocusCtaView(
            label = when {
                version.waiting -> tr("In your queue", "Na sua fila")
                update?.dlc == true -> update.title
                pct != null -> tr("Updating · $pct", "Atualizando · $pct")
                else -> tr("Updating", "Atualizando")
            },
            icon = Icons.Rounded.Schedule.takeIf { version.waiting },
            caption = if (update?.dlc == true) {
                tr("Follow it on Home.", "Acompanhe na Home.")
            } else {
                listOfNotNull(update?.builds, tr("the update runs on Home", "a atualização segue na Home")).joinToString(" · ")
            },
            status = if (update?.dlc == true) {
                FocusStatusView(if (version.waiting) tr("DLC queued", "DLC na fila") else "DLC", if (version.waiting) Icons.Rounded.Schedule else Icons.Rounded.Extension, FocusStatusView.Tone.BUSY)
            } else if (version.waiting) {
                FocusStatusView(tr("Update queued", "Atualização na fila"), Icons.Rounded.Schedule, FocusStatusView.Tone.ACCENT)
            } else {
                FocusStatusView(tr("Updating", "Atualizando"), Icons.Rounded.ArrowUpward, FocusStatusView.Tone.BUSY)
            },
        )
        // The game is still there and one tap retries, so it reads as "not yet", not as damage.
        FocusCta.UPDATE_FAILED -> {
            val action = update?.action ?: UpdateAction.RETRY
            FocusCtaView(
                label = action.label(),
                icon = when (action) {
                    UpdateAction.VERIFY -> Icons.Rounded.VerifiedUser
                    UpdateAction.OPEN_SETTINGS -> Icons.Rounded.Settings
                    else -> Icons.Rounded.Refresh
                },
                caption = listOfNotNull(update?.title, update?.note?.takeIf { it.isNotBlank() }).joinToString(" · "),
                status = FocusStatusView(tr("Not updated", "Não atualizou"), Icons.Rounded.ErrorOutline, FocusStatusView.Tone.NEUTRAL),
            )
        }
        else -> FocusCtaView(
            label = UpdateAction.UPDATE.label(),
            icon = Icons.Rounded.ArrowUpward,
            caption = listOfNotNull(update?.builds, update?.note).joinToString(" · "),
            status = FocusStatusView(tr("Update available", "Atualização disponível"), Icons.Rounded.ArrowUpward, FocusStatusView.Tone.ACCENT),
        )
    }
}

/** Second screen: the build step and the size on their own short lines (the date is in the tiles). */
internal fun updateStageCaption(cta: FocusCta, version: PalcoGameVersion, view: FocusCtaView): String {
    if (cta != FocusCta.UPDATE) return view.caption
    val from = version.installedBuild
    val to = version.latestBuild
    val step = when {
        to == null -> null
        from == null || from == to -> "Build $to"
        else -> "Build $from → $to"
    }
    return listOfNotNull(step, version.update?.note).joinToString("\n")
}

/** "Up to date · Build 22529139" / "Build 21000000"; null when the installed build is unknown. */
internal fun installedVersionLine(version: PalcoGameVersion): String? {
    val build = version.installedBuild?.let { "Build $it" }
    val current = version.update?.tone == UpdateTone.CURRENT
    return if (current) listOfNotNull(tr("Up to date", "Atualizado"), build).joinToString(" · ") else build
}

// ---------------------------------------------------------------------------------------------
// At a glance
// ---------------------------------------------------------------------------------------------

private const val UNKNOWN = "—"

private fun buildDate(version: PalcoGameVersion): FocusSpec? =
    version.latestAtSec?.takeIf { version.latestBuild != null }?.let { FocusSpec(Icons.Rounded.Event, tr("Build date", "Data do build"), formatBuildDate(it)) }

/**
 * Installed and latest build. The same number twice says nothing, so a current game shows its
 * build once and "Up to date" beside it.
 */
internal fun versionSpecs(version: PalcoGameVersion): List<FocusSpec> {
    val installed = version.installedBuild
    val latest = version.latestBuild
    val current = version.update?.tone == UpdateTone.CURRENT
    return listOfNotNull(
        FocusSpec(Icons.Rounded.Tag, tr("Installed build", "Build instalado"), installed ?: UNKNOWN),
        if (current && installed != null && installed == latest) {
            FocusSpec(Icons.Rounded.Verified, tr("Version", "Versão"), tr("Up to date", "Atualizado"), emphasized = true)
        } else {
            FocusSpec(Icons.Rounded.NewReleases, tr("Latest build", "Último build"), latest ?: UNKNOWN, emphasized = version.update?.tone == UpdateTone.AVAILABLE)
        },
        buildDate(version),
    )
}

internal fun hubcapSpecs(focus: PalcoHubcapFocus): List<FocusSpec> {
    val size = FocusSpec(Icons.Rounded.Storage, tr("Game size", "Tamanho do jogo"), focus.sizeLabel.ifBlank { UNKNOWN })
    if (focus.downloaded) return versionSpecs(focus.version) + size
    return listOfNotNull(
        size,
        FocusSpec(Icons.Rounded.NewReleases, tr("Latest build", "Último build"), focus.version.latestBuild ?: UNKNOWN),
        buildDate(focus.version),
        FocusSpec(
            icon = if (focus.manifestAvailable) Icons.Rounded.Verified else Icons.Rounded.ReportProblem,
            label = tr("Manifest", "Manifest"),
            value = if (focus.manifestAvailable) tr("Available", "Disponível") else tr("Missing", "Ausente"),
            emphasized = focus.manifestAvailable,
        ),
    )
}

internal fun librarySpecs(focus: PalcoLibraryFocus): List<FocusSpec> {
    return listOf(
        FocusSpec(Icons.Rounded.Storage, tr("Size", "Tamanho"), focus.sizeBytes.takeIf { it > 0L }?.let(::fmtBytes) ?: UNKNOWN),
    ) + versionSpecs(focus.version)
}

/** Tiles per row: a build number or a date needs about a third of a phone, never a quarter. */
internal fun specColumns(count: Int): Int = if (count == 4) 2 else 3
