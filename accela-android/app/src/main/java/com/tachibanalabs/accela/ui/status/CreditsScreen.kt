@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.tachibanalabs.accela.ui.status

import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.offerLink
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.components.accelaTopInset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.ui.text.font.FontStyle
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.heroGlow
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.AccelaWordmark
import com.tachibanalabs.accela.ui.components.EnterTheWired
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import kotlinx.coroutines.launch

private const val FAUUX_URL = "https://fauux.neocities.org/"

/**
 * Créditos / Sobre: Lain, the wordmark, who made it, and the art behind it (fauux + Serial
 * Experiments Lain) with an honest disclaimer.
 * Easter egg: 5 taps on the wordmark show a small "Let's all love Lain" message.
 */
@Composable
fun CreditsScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onUnlockSonic: () -> Unit = {},
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    var taps by remember { mutableIntStateOf(0) }
    val haptics = LocalAccelaHaptics.current
    val secret: () -> Unit = {
        taps++
        if (taps >= 5) {
            taps = 0
            haptics.perform(AccelaHaptic.Confirm)
            scope.launch {
                snackbarHostState.showSnackbar(tr("Let's all love Lain. · Enter the Wired", "Let's all love Lain. · Enter the Wired"))
            }
        } else {
            haptics.perform(AccelaHaptic.Tap)
        }
    }

    // ---- Blocks ----------------------------------------------------------------------------------
    val hero: @Composable () -> Unit = {
        // Lain on a black stage with a rose glow; the wordmark below is the 5-tap secret.
        Surface(shape = RoundedCornerShape(32.dp), color = palette.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(200.dp).heroGlow(extra.glowRose, alpha = 0.30f),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(176.dp).clip(MaterialShapes.Cookie12Sided.toShape()).background(palette.primaryContainer.copy(alpha = 0.35f)),
                    )
                    LainGif(gifRes = LainGifs.LAIN9, modifier = Modifier.fillMaxSize().padding(vertical = 8.dp))
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .expressiveClickable(haptic = null, pressedScale = PressDefaults.Chip, onClick = secret)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AccelaWordmark(height = 46.dp)
                    Spacer(Modifier.height(6.dp))
                    EnterTheWired(height = 12.dp)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "“Present day. Present time.”",
                    style = MaterialTheme.typography.titleMedium.copy(fontStyle = FontStyle.Italic),
                    color = palette.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text("— Lain Iwakura", style = MaterialTheme.typography.labelLarge, color = palette.onSurfaceVariant)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
    val developer: @Composable () -> Unit = {
        CreditsCard(title = tr("Developed by", "Desenvolvido por")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(Color.Black), contentAlignment = Alignment.Center) {
                    LainGif(gifRes = R.raw.fauux_wired_eye, modifier = Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lain Iwakura", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("Mimorigasaka, Setagaya Ward, Tokyo", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                }
            }
            Text(
                text = tr(
                    "ACCELA / Enter The Wired belong to the ACCELA desktop app. This app is an unofficial community port for Android, built for dual-screen handhelds and phones.",
                    "ACCELA / Enter The Wired são do ACCELA desktop. Este app é um port comunitário não oficial para Android, feito para portáteis de tela dupla e celulares.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
            )
        }
    }
    val art: @Composable () -> Unit = {
        CreditsCard(title = tr("Art & references", "Arte e referências")) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = palette.primaryContainer.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).expressiveClickable {
                    if (!context.openLink(FAUUX_URL)) scope.launch { snackbarHostState.offerLink(context, FAUUX_URL) }
                },
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
                        LainGif(gifRes = R.raw.fauux_eye, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("fauux", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text(
                            tr("Wired art, Lain GIFs and the eye that inspired ACCELA", "Arte wired, GIFs da Lain e o olho que inspirou o ACCELA"),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = tr("Open fauux.neocities.org", "Abrir fauux.neocities.org"), tint = palette.primary, modifier = Modifier.size(20.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(palette.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Favorite, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Serial Experiments Lain", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                    Text(
                        tr("Lain Iwakura, the Wired and the “Let's all love Lain” references", "Lain Iwakura, a Wired e as referências a “Let's all love Lain”"),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = tr(
                    "Artwork and references belong to their respective authors; ACCELA Android is an unofficial community port and claims no ownership over them.",
                    "Artes e referências pertencem aos respectivos autores; o ACCELA Android é um port comunitário não oficial e não reivindica titularidade sobre elas.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
            )
        }
    }
    val app: @Composable () -> Unit = {
        CreditsCard(title = tr("This app", "Este app")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(
                    painter = painterResource(R.drawable.accela_splash_icon),
                    contentDescription = tr("ACCELA icon", "Ícone ACCELA"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(52.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("ACCELA Android", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("v${state.versionName}", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                }
                Image(
                    painter = painterResource(R.drawable.navi_badge),
                    contentDescription = "Powered by Navi",
                    modifier = Modifier.height(22.dp),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("arm64-v8a", "Android 8+", "Material 3 Expressive", "EN · PT-BR").forEach { label ->
                    Surface(shape = PillShape, color = palette.surfaceContainerHighest, contentColor = palette.onSurfaceVariant) {
                        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            Text(
                text = tr(
                    "Unofficial community port of ACCELA desktop for Android. You are responsible for the files you download. Not affiliated with Valve, Steam or Hubcap.",
                    "Port comunitário não oficial do ACCELA desktop para Android. Você é responsável pelos arquivos que baixa. Não há vínculo com a Valve, com a Steam ou com o Hubcap.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .accelaTopInset()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        AccelaBackHeader(
            title = tr("Credits & about", "Créditos e sobre"),
            subtitle = tr("Let's all love Lain", "Let's all love Lain"),
            onBack = onBack,
        )
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxWidth >= 720.dp) {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(
                        modifier = Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        hero()
                        developer()
                        Spacer(Modifier.height(8.dp))
                    }
                    Column(
                        modifier = Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        art()
                        app()
                        Spacer(Modifier.height(8.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    hero()
                    developer()
                    art()
                    app()
                    Text(
                        text = tr(
                            "5 taps on the wordmark: a little wired secret",
                            "5 toques no wordmark: um pequeno segredo da Wired",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** M3E section card with a sentence-case title (no overline). */
@Composable
private fun CreditsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onSurface)
            content()
        }
    }
}
