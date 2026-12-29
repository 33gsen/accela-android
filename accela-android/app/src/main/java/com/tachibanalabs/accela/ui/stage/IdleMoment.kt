package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * The resting face of the second screen: Lain in the cables, larger than the display, the
 * invitation, and the two places you can go from here with what is really in them.
 */

/**
 * Full-bleed art behind the idle scene. It belongs to the host (not to the scene) so it can run to
 * the edges and recede on its own while the next scene arrives over it.
 */
@Composable
internal fun IdleArt(visible: Boolean) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(700)) + scaleIn(tween(1400, easing = EmphasizedDecelerate), initialScale = 1.06f),
        exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(320)) + scaleOut(tween(420), targetScale = 1.05f),
        label = "idle-art",
        modifier = Modifier.fillMaxSize(),
    ) {
        // Black across the whole display, so the layer fades evenly over the previous game's art.
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            val tall = maxHeight > maxWidth
            val art: Dp = if (tall) maxWidth * 1.05f else maxHeight * 1.12f
            StageLain(
                gifRes = R.raw.fauux_cables,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    // The GIF is black around the figure: it melts into the stage, no frame needed.
                    .offset(x = if (tall) 16.dp else art * 0.10f, y = if (tall) 0.dp else (-14).dp)
                    .size(width = art * (758f / 866f), height = art)
                    .drawWithContent {
                        drawContent()
                        if (!tall) {
                            drawRect(Brush.horizontalGradient(0f to Color.Black, 0.42f to Color.Black.copy(alpha = 0.30f), 0.7f to Color.Transparent))
                        }
                        drawRect(Brush.verticalGradient(0.42f to Color.Transparent, 0.92f to Color.Black))
                    },
            )
        }
    }
}

@Composable
internal fun IdleMoment(scene: CompanionScene, ctx: StageContext) {
    val c = MaterialTheme.colorScheme
    val stats = scene.state.stats
    val reduced = rememberReducedMotion()
    StageFill(textHeight = 310.dp, artMin = 0.dp) {
        Spacer(Modifier.weight(1f))
        Text(
            text = tr("Enter\nthe Wired", "Entre\nno Wired"),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 60.sp, lineHeight = 60.sp, letterSpacing = (-2).sp),
            fontWeight = FontWeight.Black,
            color = c.onBackground,
            modifier = Modifier.focusReveal(0, reduced),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = tr("What you open on the main screen shows up here.", "O que você abrir na tela principal aparece aqui."),
            style = MaterialTheme.typography.bodyLarge,
            color = c.onSurface.copy(alpha = 0.78f),
            modifier = Modifier.widthIn(max = 300.dp).focusReveal(1, reduced),
        )
        Spacer(Modifier.height(22.dp))
        Row(modifier = Modifier.fillMaxWidth().focusReveal(2, reduced), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IdleDoor(
                icon = Icons.Rounded.Search,
                title = tr("Search", "Buscar"),
                line = searchLine(stats),
                index = 0,
                modifier = Modifier.weight(1f),
            ) { PalcoActions.onOpenHubcap() }
            IdleDoor(
                icon = Icons.Rounded.LibraryMusic,
                title = tr("Library", "Biblioteca"),
                line = libraryLine(stats),
                index = 1,
                modifier = Modifier.weight(1f),
            ) { PalcoActions.onOpenLibrary() }
        }
        Spacer(Modifier.height(18.dp))
        PresentDay(Modifier.focusReveal(3, reduced))
    }
}

internal fun searchLine(stats: PalcoStats): String = when {
    stats.needsKey -> tr("Set up Hubcap to search", "Configure o Hubcap para buscar")
    stats.apiOnline == false -> tr("Hubcap is offline", "Hubcap fora do ar")
    !stats.apiUsage.isNullOrBlank() -> tr("${stats.apiUsage} used today", "${stats.apiUsage} usados hoje")
    else -> tr("Find a game on Hubcap", "Ache um jogo no Hubcap")
}

internal fun libraryLine(stats: PalcoStats): String {
    val n = stats.libraryGames
    if (n <= 0) return tr("No games yet", "Nenhum jogo ainda")
    val games = if (n == 1) tr("1 game", "1 jogo") else tr("$n games", "$n jogos")
    return if (stats.libraryBytes > 0L) "$games · ${fmtBytes(stats.libraryBytes)}" else games
}

@Composable
private fun IdleDoor(icon: ImageVector, title: String, line: String, index: Int, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.expressiveClickable(pressedScale = PressDefaults.Card, shape = connectedShape(index, 1, outer = 28.dp), onClick = onClick),
        shape = connectedShape(index, 1, outer = 28.dp),
        color = c.surfaceContainerHigh.copy(alpha = 0.86f),
        contentColor = c.onSurface,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = c.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(line, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Present day, present time" — taken literally. Wakes once a minute, on the minute. */
@Composable
private fun PresentDay(modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - (now.second * 1_000L + now.nano / 1_000_000L))
        }
    }
    val locale = if (AppText.language == AppLanguage.PT_BR) Locale.forLanguageTag("pt-BR") else Locale.US
    val day = now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    val time = now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    Row(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$day, $time" },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Stamp("PRESENT DAY", day, c.onSurfaceVariant)
        Stamp("PRESENT TIME", time, c.onSurfaceVariant)
    }
}

@Composable
private fun Stamp(label: String, value: String, color: Color) {
    Row {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.5.sp), color = color.copy(alpha = 0.7f), maxLines = 1, modifier = Modifier.alignByBaseline())
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.alignByBaseline())
    }
}
