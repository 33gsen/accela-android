package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.data.GameVersion
import com.tachibanalabs.accela.data.UpdateState
import com.tachibanalabs.accela.data.UpdateUnknown
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.UpdateFailure
import com.tachibanalabs.accela.ui.state.UpdatePreparation
import com.tachibanalabs.accela.ui.state.UpdatesUiState
import com.tachibanalabs.accela.ui.state.approxSize
import com.tachibanalabs.accela.ui.state.formatBuildDate
import com.tachibanalabs.accela.ui.state.formatWhen
import com.tachibanalabs.accela.ui.state.versionJobs

/** What the version line of a game is saying right now. */
enum class UpdateTone { QUIET, CURRENT, AVAILABLE, BUSY, FAILED }

enum class UpdateAction { UPDATE, RETRY, VERIFY, OPEN_SETTINGS, CANCEL }

/** The slice of the app state the Library needs for versions; ignores unrelated download ticks. */
data class LibraryUpdates(
    val ui: UpdatesUiState = UpdatesUiState(),
    /** Queued/running updates by game folder. */
    val jobs: Map<String, QueueJob> = emptyMap(),
    /** Changes whenever a job ends well or a DLC is removed, so the Library re-reads the folders. */
    val finishedJobId: String? = null,
    /** The engine can answer now (installed, and not busy with a download). */
    val canCheck: Boolean = false,
    /** A download or update is writing game files right now. */
    val jobRunning: Boolean = false,
    /** Why the last update job stopped halfway, by game folder (until it is retried or dismissed). */
    val stopped: Map<String, UpdateFailure> = emptyMap(),
) {
    fun view(path: String): UpdateView = UpdateView.of(
        version = ui.version(path),
        job = jobs[path],
        preparing = ui.preparing?.takeIf { it.path == path },
        // A stopped job still leaves something to finish; once the game is current it is history.
        failure = ui.failures[path] ?: stopped[path]?.takeIf { ui.version(path)?.available != null },
    )

    /** The game's files are about to change or changing: no delete, no compatibility fix. */
    fun locked(path: String): Boolean = path in jobs || ui.preparing?.path == path

    companion object {
        fun from(state: AppUiState) = LibraryUpdates(
            ui = state.updates,
            jobs = state.jobs.versionJobs().associateBy { it.destinationOverride.orEmpty() },
            canCheck = state.engine.available && !state.hasActive,
            jobRunning = state.hasActive,
            finishedJobId = (state.lastFinished?.takeIf { it.status == JobStatus.DONE }?.id to state.updates.changes)
                .takeIf { (job, changes) -> job != null || changes > 0 }?.toString(),
            stopped = stoppedBy(state.lastFinished),
        )

        private fun stoppedBy(job: QueueJob?): Map<String, UpdateFailure> {
            val path = job?.destinationOverride ?: return emptyMap()
            if (!job.isUpdate || (job.status != JobStatus.FAILED && job.status != JobStatus.CANCELLED)) return emptyMap()
            val title = job.errorTitle?.takeIf { it.isNotBlank() } ?: tr("Update failed", "Falha na atualização")
            return mapOf(path to UpdateFailure(title = title, body = job.errorMessage.orEmpty()))
        }
    }
}

/** One game's version, in words. Pure, so every state is JVM-tested. */
data class UpdateView(
    val tone: UpdateTone,
    val title: String,
    /** "Build 21000000 → 22529139 · 27/03/2026"; null when nothing is known. */
    val builds: String? = null,
    /** Explanation or size, in one sentence. */
    val note: String? = null,
    val action: UpdateAction? = null,
    /** 0..1 while busy; null = indeterminate. */
    val progress: Float? = null,
    /** What runs is a change of DLC: [title] says all of it, and the version stays as it is. */
    val dlc: Boolean = false,
) {
    val busy: Boolean get() = tone == UpdateTone.BUSY

    companion object {
        /** The running job wins, then the fetch, then why the last try stopped, then the comparison. */
        fun of(
            version: GameVersion?,
            job: QueueJob? = null,
            preparing: UpdatePreparation? = null,
            failure: UpdateFailure? = null,
        ): UpdateView {
            val v = version ?: GameVersion()
            return when {
                job != null -> UpdateView(
                    tone = UpdateTone.BUSY,
                    title = when {
                        !job.isActive -> tr("Waiting in the queue", "Na fila")
                        job.isDlcOnly -> listOfNotNull(job.updateLabel, job.progress?.let(::percent)).joinToString(" · ")
                        job.progress != null -> tr("Updating · ${percent(job.progress)}", "Atualizando · ${percent(job.progress)}")
                        else -> tr("Updating", "Atualizando")
                    },
                    builds = job.updateLabel.takeUnless { job.isDlcOnly },
                    progress = job.progress,
                    dlc = job.isDlcOnly,
                )
                preparing?.removing == true -> UpdateView(UpdateTone.BUSY, tr("Removing DLC", "Removendo DLC"), builds(v), dlc = true)
                preparing != null -> UpdateView(
                    tone = UpdateTone.BUSY,
                    title = if (preparing.verifying) tr("Checking the manifest", "Conferindo o manifest") else tr("Getting the manifest", "Baixando o manifest"),
                    builds = builds(v),
                    action = UpdateAction.CANCEL,
                    progress = preparing.fraction,
                )
                failure != null && failure.updateFirst ->
                    UpdateView(UpdateTone.AVAILABLE, failure.title, builds(v), failure.body, UpdateAction.UPDATE)
                failure != null && !failure.canRetry ->
                    UpdateView(tone = UpdateTone.QUIET, title = failure.title, builds = builds(v), note = failure.body)
                failure != null -> UpdateView(
                    tone = UpdateTone.FAILED,
                    title = failure.title,
                    builds = builds(v),
                    note = failure.body,
                    action = when (failure.kind) {
                        HubcapErrorKind.CLOUDFLARE -> UpdateAction.VERIFY
                        HubcapErrorKind.MISSING_KEY, HubcapErrorKind.UNAUTHORIZED -> UpdateAction.OPEN_SETTINGS
                        else -> UpdateAction.RETRY
                    },
                )
                else -> idle(v)
            }
        }

        private fun idle(v: GameVersion): UpdateView = when (val state = v.state) {
            is UpdateState.Available -> UpdateView(
                tone = UpdateTone.AVAILABLE,
                title = tr("Update available", "Atualização disponível"),
                builds = builds(v),
                note = state.plan.maxDownloadBytes?.let {
                    if (state.plan.newDlc.isEmpty()) tr("Downloads up to ${approxSize(it)}", "Baixa até ${approxSize(it)}")
                    else tr("Downloads up to ${approxSize(it)}, new DLC included", "Baixa até ${approxSize(it)}, com DLC nova")
                },
                action = UpdateAction.UPDATE,
            )
            UpdateState.UpToDate -> UpdateView(UpdateTone.CURRENT, tr("Up to date", "Atualizado"), builds(v))
            UpdateState.Checking -> UpdateView(UpdateTone.QUIET, tr("Checking", "Verificando"), builds(v))
            UpdateState.Error -> UpdateView(
                tone = UpdateTone.QUIET,
                title = tr("Couldn't check", "Não consegui verificar"),
                builds = builds(v),
                note = tr("The server didn't answer. Try again later.", "O servidor não respondeu. Tente mais tarde."),
            )
            is UpdateState.Unknown -> UpdateView(
                tone = UpdateTone.QUIET,
                title = if (state.reason == UpdateUnknown.NOT_CHECKED) tr("Not checked yet", "Ainda não verificado") else tr("Can't compare versions", "Sem como comparar versões"),
                builds = builds(v),
                note = when (state.reason) {
                    UpdateUnknown.NOT_CHECKED -> null
                    UpdateUnknown.NO_APP_ID -> tr("This folder has no AppID.", "Esta pasta não tem AppID.")
                    UpdateUnknown.NO_BUILD -> tr("ACCELA didn't record which build is installed.", "O ACCELA não registrou qual build está instalado.")
                    UpdateUnknown.NO_PUBLIC_INFO -> tr("There are no public builds of this game.", "Não há builds públicos deste jogo.")
                },
            )
        }

        /** Installed → latest when they differ; the date always belongs to the latest build. */
        fun builds(v: GameVersion): String? {
            val from = v.installedBuild
            val to = v.latestBuild
            val date = v.latestAtSec?.let(::formatBuildDate)
            return when {
                v.available != null && to != null && from != null && from != to -> listOfNotNull("Build $from → $to", date).joinToString(" · ")
                v.available != null && to != null -> listOfNotNull("Build $to", date).joinToString(" · ")
                from != null && from == to -> listOfNotNull("Build $from", date).joinToString(" · ")
                from != null -> "Build $from"
                to != null -> listOfNotNull(tr("Latest build $to", "Build mais recente $to"), date).joinToString(" · ")
                else -> null
            }
        }

        private fun percent(value: Float): String = "${(value.coerceIn(0f, 1f) * 100).toInt()}%"
    }
}

fun UpdateAction.label(): String = when (this) {
    UpdateAction.UPDATE -> tr("Update", "Atualizar")
    UpdateAction.RETRY -> tr("Try again", "Tentar de novo")
    UpdateAction.VERIFY -> tr("Open verification", "Abrir verificação")
    UpdateAction.OPEN_SETTINGS -> tr("Open Settings", "Abrir Ajustes")
    UpdateAction.CANCEL -> tr("Cancel", "Cancelar")
}

/** Label of the Library's update pill: one short answer, the details live in the sheet. */
fun updatesSummary(ui: UpdatesUiState): String {
    val count = ui.availableCount
    return when {
        ui.checking -> tr("Checking for updates", "Verificando atualizações")
        count == 1 -> tr("1 update available", "1 atualização disponível")
        count > 1 -> tr("$count updates available", "$count atualizações disponíveis")
        ui.checkFailed -> tr("Couldn't check for updates", "Não consegui verificar")
        ui.lastCheckedAtMs == null -> tr("Check for updates", "Verificar atualizações")
        else -> tr("No updates found", "Nenhuma atualização")
    }
}

/** Sheet subtitle: when Steam last answered, and whether the latest try failed. */
fun lastCheckedLabel(ui: UpdatesUiState, nowMs: Long = System.currentTimeMillis()): String {
    val last = ui.lastCheckedAtMs?.let { formatWhen(it, nowMs) }
    return when {
        ui.checking -> tr("Looking for the latest builds", "Procurando os builds mais recentes")
        ui.checkFailed && last != null -> tr("The server didn't answer · last check $last", "O servidor não respondeu · última verificação $last")
        ui.checkFailed -> tr("The server didn't answer. Check your connection.", "O servidor não respondeu. Confira sua conexão.")
        last != null -> tr("Last check $last", "Última verificação $last")
        else -> tr("Nothing checked yet", "Nada verificado ainda")
    }
}
