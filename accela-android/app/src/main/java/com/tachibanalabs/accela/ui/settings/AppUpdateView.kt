package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.AppUpdatePolicy
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppUpdatePhase
import com.tachibanalabs.accela.ui.state.AppUpdateState
import com.tachibanalabs.accela.ui.state.AppUpdateStep
import com.tachibanalabs.accela.ui.state.formatBuildDate
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.state.formatWhen
import java.time.Instant

internal enum class AppUpdateTone { QUIET, GOOD, NEW, BUSY, PROBLEM }

internal enum class AppUpdateAction { CHECK, DOWNLOAD, CANCEL, INSTALL, RETRY, DOWNLOAD_AGAIN, ALLOW }

/** Everything the update card says, decided without Compose. */
internal data class AppUpdateView(
    val title: String,
    val body: String,
    val tone: AppUpdateTone,
    val action: AppUpdateAction? = null,
    val actionEnabled: Boolean = true,
    /** "What's new" is only shown for a version the user doesn't have yet. */
    val release: UpdateInfo? = null,
    val showProgress: Boolean = false,
    val progress: Float? = null,
)

internal fun AppUpdateAction.label(): String = when (this) {
    AppUpdateAction.CHECK -> tr("Check for updates", "Verificar atualizações")
    AppUpdateAction.DOWNLOAD -> tr("Download and install", "Baixar e instalar")
    AppUpdateAction.CANCEL -> tr("Cancel", "Cancelar")
    AppUpdateAction.INSTALL -> tr("Install update", "Instalar atualização")
    AppUpdateAction.RETRY -> tr("Try again", "Tentar de novo")
    AppUpdateAction.DOWNLOAD_AGAIN -> tr("Download again", "Baixar de novo")
    AppUpdateAction.ALLOW -> tr("Open permission", "Abrir permissão")
}

internal fun appUpdateView(ui: AppUpdateState, gameJobRunning: Boolean, now: Long = System.currentTimeMillis()): AppUpdateView {
    val latest = ui.latest
    val version = latest?.versionName.orEmpty()
    val release = latest.takeIf { ui.available }
    return when (val phase = ui.phase) {
        AppUpdatePhase.Idle -> AppUpdateView(
            title = tr("Not checked yet", "Ainda não verificado"),
            body = tr("New versions come from ACCELA's GitHub.", "As versões novas vêm do GitHub do ACCELA."),
            tone = AppUpdateTone.QUIET,
            action = AppUpdateAction.CHECK,
        )

        AppUpdatePhase.Checking -> AppUpdateView(
            title = tr("Checking GitHub", "Verificando o GitHub"),
            body = ui.checkedAtMs?.let { checkedLabel(it, now) } ?: tr("Looking for the latest version", "Procurando a versão mais recente"),
            tone = AppUpdateTone.BUSY,
            release = release,
        )

        AppUpdatePhase.UpToDate -> AppUpdateView(
            title = if (latest == null) tr("No version published yet", "Nenhuma versão publicada ainda") else tr("ACCELA is up to date", "O ACCELA está atualizado"),
            body = listOfNotNull(
                latest?.let { tr("Latest: ${it.versionName}", "Mais recente: ${it.versionName}") },
                ui.checkedAtMs?.let { checkedLabel(it, now) },
            ).joinToString(" · "),
            tone = if (latest == null) AppUpdateTone.QUIET else AppUpdateTone.GOOD,
            action = AppUpdateAction.CHECK,
        )

        AppUpdatePhase.Available -> AppUpdateView(
            title = tr("ACCELA $version is available", "ACCELA $version disponível"),
            body = if (latest?.installable == true) {
                releaseFacts(latest)
            } else {
                tr(
                    "This version has no APK that ACCELA can verify. Get it on GitHub.",
                    "Esta versão não tem um APK que o ACCELA consiga verificar. Baixe pelo GitHub.",
                )
            },
            tone = AppUpdateTone.NEW,
            action = AppUpdateAction.DOWNLOAD.takeIf { latest?.installable == true },
            release = release,
        )

        is AppUpdatePhase.Downloading -> AppUpdateView(
            title = tr("Downloading $version", "Baixando $version"),
            body = listOfNotNull(
                phase.progress?.let { "${(it * 100).toInt()}%" },
                phase.totalBytes?.let { tr("${formatBytes(phase.doneBytes)} of ${formatBytes(it)}", "${formatBytes(phase.doneBytes)} de ${formatBytes(it)}") }
                    ?: formatBytes(phase.doneBytes),
            ).joinToString(" · "),
            tone = AppUpdateTone.BUSY,
            action = AppUpdateAction.CANCEL,
            release = release,
            showProgress = true,
            progress = phase.progress,
        )

        AppUpdatePhase.Downloaded -> AppUpdateView(
            title = tr("$version is ready to install", "$version pronta para instalar"),
            body = if (gameJobRunning) {
                tr("Installing closes ACCELA. Wait for the game download to finish.", "Instalar fecha o ACCELA. Espere o download do jogo terminar.")
            } else {
                tr("Android asks you to confirm. Your settings and games stay.", "O Android pede sua confirmação. Seus ajustes e jogos continuam.")
            },
            tone = AppUpdateTone.NEW,
            action = AppUpdateAction.INSTALL,
            actionEnabled = !gameJobRunning,
            release = release,
        )

        AppUpdatePhase.Installing -> AppUpdateView(
            title = tr("Installing $version", "Instalando $version"),
            body = tr(
                "Confirm in Android's installer. ACCELA closes to finish; then open it again.",
                "Confirme no instalador do Android. O ACCELA fecha para concluir; depois é só abrir de novo.",
            ),
            tone = AppUpdateTone.BUSY,
            release = release,
            showProgress = true,
        )

        is AppUpdatePhase.Failed -> {
            val (title, body) = failureText(phase.kind, latest)
            AppUpdateView(
                title = title,
                body = body,
                tone = AppUpdateTone.PROBLEM,
                action = when {
                    phase.kind == AppUpdateFailure.PERMISSION -> AppUpdateAction.ALLOW
                    phase.kind == AppUpdateFailure.HASH || phase.kind == AppUpdateFailure.SIGNATURE -> AppUpdateAction.DOWNLOAD_AGAIN
                    else -> AppUpdateAction.RETRY
                },
                actionEnabled = phase.step != AppUpdateStep.INSTALL || !gameJobRunning,
                release = release,
            )
        }
    }
}

/** What went wrong and what to do about it. */
internal fun failureText(kind: AppUpdateFailure, latest: UpdateInfo?): Pair<String, String> = when (kind) {
    AppUpdateFailure.OFFLINE ->
        tr("Couldn't reach GitHub", "Não foi possível acessar o GitHub") to
            tr("Check your connection and try again.", "Confira sua conexão e tente de novo.")
    AppUpdateFailure.SERVER ->
        tr("GitHub didn't answer as expected", "O GitHub não respondeu como esperado") to
            tr("Try again in a few minutes.", "Tente de novo em alguns minutos.")
    AppUpdateFailure.SPACE ->
        tr("Not enough space", "Espaço insuficiente") to (
            latest?.size?.let { formatBytes(AppUpdatePolicy.requiredBytes(it)) }
                ?.let { tr("Free up about $it of internal storage and try again.", "Libere cerca de $it do armazenamento interno e tente de novo.") }
                ?: tr("Free up some internal storage and try again.", "Libere espaço no armazenamento interno e tente de novo.")
            )
    AppUpdateFailure.HASH ->
        tr("The download doesn't match the release", "O download não confere com a versão publicada") to
            tr("Its SHA-256 is different, so the file was deleted. Nothing was installed.", "O SHA-256 é diferente, então o arquivo foi apagado. Nada foi instalado.")
    AppUpdateFailure.SIGNATURE ->
        tr("The APK isn't signed like this app", "O APK não tem a mesma assinatura deste app") to
            tr("ACCELA only installs versions from the same author. Nothing was installed.", "O ACCELA só instala versões do mesmo autor. Nada foi instalado.")
    AppUpdateFailure.PERMISSION ->
        tr("Android needs your permission", "O Android precisa da sua permissão") to
            tr("Allow ACCELA to install apps and come back. The installation continues by itself.", "Permita que o ACCELA instale apps e volte. A instalação continua sozinha.")
    AppUpdateFailure.INSTALL ->
        tr("Android didn't install the update", "O Android não instalou a atualização") to
            tr("Try again, or get the APK on GitHub.", "Tente de novo ou baixe o APK pelo GitHub.")
}

/** "Dec 28, 2026 · 110 MB": only what the release says. */
internal fun releaseFacts(info: UpdateInfo): String = listOfNotNull(
    info.publishedAt?.let { runCatching { formatBuildDate(Instant.parse(it).epochSecond) }.getOrNull() },
    info.size?.let(::formatBytes),
).joinToString(" · ").ifEmpty { tr("Published on GitHub", "Publicada no GitHub") }

private fun checkedLabel(atMs: Long, now: Long): String = formatWhen(atMs, now).let { tr("Checked $it", "Verificado $it") }

/** One line for the section header, the section list and the About row. */
internal fun appUpdateSummary(ui: AppUpdateState): String = when {
    ui.phase is AppUpdatePhase.Downloading -> tr("Downloading ${ui.latest?.versionName}", "Baixando ${ui.latest?.versionName}")
    ui.available -> tr("${ui.latest?.versionName} available", "${ui.latest?.versionName} disponível")
    ui.phase == AppUpdatePhase.UpToDate && ui.latest != null -> tr("Up to date", "Atualizado")
    else -> tr("From GitHub", "Pelo GitHub")
}
