package com.tachibanalabs.accela.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.util.startOnMainDisplay

/** Web pages ACCELA sends people to. */
internal const val DISCORD_INVITE_URL = "https://discord.gg/pZRAnsqAKp"

/** Opens [url] outside the app, always on the main display. False when nothing can open it. */
internal fun Context.openLink(url: String): Boolean = startOnMainDisplay(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

internal object LinkCopy {
    /** "https://discord.gg/x" → "discord.gg". */
    fun site(url: String): String = url.substringAfter("://").substringBefore('/').removePrefix("www.")
    fun noBrowser(url: String) = tr("No browser could open ${site(url)}", "Nenhum navegador conseguiu abrir ${site(url)}")
    fun copy() = tr("Copy link", "Copiar link")
    fun copied() = tr("Link copied", "Link copiado")
}

/** What to do about a link that no app opened: say so and offer to copy it. */
internal suspend fun SnackbarHostState.offerLink(context: Context, url: String) {
    currentSnackbarData?.dismiss()
    val answer = showSnackbar(LinkCopy.noBrowser(url), actionLabel = LinkCopy.copy(), duration = SnackbarDuration.Long)
    if (answer == SnackbarResult.ActionPerformed) {
        copyText(context, url)
        showSnackbar(LinkCopy.copied())
    }
}
