package com.tachibanalabs.accela.ui.update

import androidx.compose.ui.geometry.Rect
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.settings.AppUpdateTone
import com.tachibanalabs.accela.ui.settings.AppUpdateView
import com.tachibanalabs.accela.ui.settings.appUpdateView
import com.tachibanalabs.accela.ui.settings.releaseFacts
import com.tachibanalabs.accela.ui.state.AppUpdatePhase
import com.tachibanalabs.accela.ui.state.AppUpdateState

/** The top of a full-screen moment: a line, the version in huge type and what is known about it. */
internal data class MomentHero(
    val headline: String,
    val version: String,
    val facts: String,
    val art: Int,
    val problem: Boolean = false,
)

/** What the update's own screen says, decided without Compose. The flow itself is Settings' [AppUpdateView]. */
internal data class UpdateMomentView(
    val hero: MomentHero,
    val flow: AppUpdateView,
    /** Beside the buttons; null when the top already says everything. */
    val status: String?,
    /** No APK that ACCELA can verify: the main button opens the release page. */
    val githubOnly: Boolean,
    /** Null when it can't be closed: the update is what there is to do. */
    val closeLabel: String?,
)

/** Null when there is no newer version to talk about. */
internal fun updateMomentView(
    ui: AppUpdateState,
    installedVersion: String,
    gameJobRunning: Boolean,
    now: Long = System.currentTimeMillis(),
): UpdateMomentView? {
    val info = ui.latest?.takeIf { ui.available } ?: return null
    val flow = appUpdateView(ui, gameJobRunning, now)
    val waiting = ui.phase == AppUpdatePhase.Available
    val working = ui.phase is AppUpdatePhase.Downloading || ui.phase == AppUpdatePhase.Installing
    return UpdateMomentView(
        hero = MomentHero(
            headline = when (ui.phase) {
                AppUpdatePhase.Available -> tr("A new ACCELA is out", "Saiu uma versão nova do ACCELA")
                is AppUpdatePhase.Downloading -> tr("Downloading", "Baixando")
                AppUpdatePhase.Downloaded -> tr("Ready to install", "Pronta para instalar")
                AppUpdatePhase.Installing -> tr("Installing", "Instalando")
                else -> flow.title
            },
            version = info.versionName,
            facts = releaseFacts(info) + " · " + tr("you have $installedVersion", "você tem a $installedVersion"),
            art = when (ui.phase) {
                AppUpdatePhase.Checking, is AppUpdatePhase.Downloading -> LainGifs.LAIN3
                AppUpdatePhase.Downloaded -> LainGifs.LAIN5
                AppUpdatePhase.Installing -> LainGifs.LAIN11
                is AppUpdatePhase.Failed -> LainGifs.LAIN6
                else -> LainGifs.LAIN4
            },
            problem = flow.tone == AppUpdateTone.PROBLEM,
        ),
        flow = flow,
        status = if (waiting && !ui.canPutOff(gameJobRunning)) tr("Update to keep using ACCELA.", "Atualize para continuar usando o ACCELA.")
        else flow.body.takeIf { it.isNotEmpty() && !(waiting && info.installable) },
        githubOnly = waiting && !info.installable,
        closeLabel = when {
            !ui.canPutOff(gameJobRunning) -> null
            working -> tr("Hide", "Ocultar")
            ui.phase is AppUpdatePhase.Failed -> tr("Not now", "Agora não")
            else -> tr("Later", "Depois")
        },
    )
}

internal fun noNotes(): String = tr("This release came without notes.", "Esta versão saiu sem notas.")

internal fun whatsNewHero(version: String): MomentHero = MomentHero(
    headline = tr("What's new in", "O que há de novo na"),
    version = version,
    facts = tr("The version you have", "A versão que você tem"),
    art = LainGifs.LAIN11,
)

internal object MomentMotion {
    /**
     * Where a moment grows from and shrinks back to: a pill around a point of the screen ([x], [y] as
     * fractions), kept [margin] away from the edges. Around the dock's centre it is the dock itself.
     */
    fun origin(x: Float, y: Float, width: Float, height: Float, pillWidth: Float, pillHeight: Float, margin: Float): Rect {
        val w = pillWidth.coerceAtMost(width - margin * 2).coerceAtLeast(1f)
        val h = pillHeight.coerceAtMost(height - margin * 2).coerceAtLeast(1f)
        val left = (x * width - w / 2).coerceIn(margin, (width - margin - w).coerceAtLeast(margin))
        val top = (y * height - h / 2).coerceIn(margin, (height - margin - h).coerceAtLeast(margin))
        return Rect(left, top, left + w, top + h)
    }

    /** The version fills the width without wrapping, from "1.6.1" to "1.10.12-beta". */
    fun versionSize(version: String, compact: Boolean): Int = when {
        version.length <= 5 -> if (compact) 64 else 88
        version.length <= 7 -> if (compact) 54 else 68
        else -> 40
    }
}
