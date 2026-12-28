package com.tachibanalabs.accela.ui.components

import android.graphics.drawable.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.asDrawable
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.WindowShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlin.math.abs

/**
 * Curated Lain/Navi GIF mapping (DESIGN_SPEC §10.1.5 + design/assets/README.md).
 * The hero GIF is chosen by phase; during "Baixando" it varies deterministically by file name
 * (lain3 is the preferred hero, matching the processing mockup).
 */
object LainGifs {
    val MAIN = R.raw.main
    val NAVI = R.raw.navi
    val LAIN1 = R.raw.downloading_lain1
    val LAIN2 = R.raw.downloading_lain2
    val LAIN3 = R.raw.downloading_lain3
    val LAIN4 = R.raw.downloading_lain4
    val LAIN5 = R.raw.downloading_lain5
    val LAIN6 = R.raw.downloading_lain6
    val LAIN7 = R.raw.downloading_lain7
    val LAIN8 = R.raw.downloading_lain8
    val LAIN9 = R.raw.downloading_lain9
    val LAIN10 = R.raw.downloading_lain10
    val LAIN11 = R.raw.downloading_lain11

    /** Deterministic download hero: mostly lain3, occasionally lain1/lain4. */
    fun downloadHero(fileName: String): Int = when (abs(fileName.hashCode()) % 4) {
        0, 1 -> LAIN3
        2 -> LAIN1
        else -> LAIN4
    }

    fun forPhase(phase: JobPhase, fileName: String): Int = when (phase) {
        JobPhase.LENDO_ZIP -> LAIN2
        JobPhase.BAIXANDO -> downloadHero(fileName)
        JobPhase.STEAMLESS -> LAIN5
        JobPhase.GOLDBERG -> LAIN11
        JobPhase.FINALIZANDO -> LAIN11
        JobPhase.CONCLUIDO -> LAIN11
        JobPhase.FALHOU -> if (fileName.contains("rede", true) || fileName.contains("net", true)) LAIN10 else LAIN6
    }

    fun forJob(job: QueueJob?): Int = when {
        job == null -> MAIN
        job.status == JobStatus.DONE -> LAIN11
        job.status == JobStatus.FAILED -> LAIN6
        else -> forPhase(job.phase, job.fileName)
    }
}

/**
 * Lain/Navi GIF via Coil 3 (`coil-gif` installed in [com.tachibanalabs.accela.AccelaApplication]).
 * When animations are off (Ajustes → GIFs or system reduced motion) a static, hand-made fallback
 * is shown instead of a frozen frame.
 */
@Composable
fun LainGif(
    gifRes: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    animated: Boolean = true,
    alpha: Float = 1f,
) {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val shouldAnimate = animated && !reduced
    if (shouldAnimate) {
        val request = remember(gifRes, context) {
            ImageRequest.Builder(context)
                .data(gifRes)
                .memoryCacheKey("accela-gif-$gifRes")
                .crossfade(AccelaMotion.HERO_FADE_MS)
                .build()
        }
        val visible = surfaceVisible()
        var playing by remember(request) { mutableStateOf<Animatable?>(null) }
        // Out of sight it holds its frame; the art is still there the moment the page slides in.
        LaunchedEffect(playing, visible) {
            if (visible) playing?.start() else playing?.stop()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = contentScale,
            onSuccess = { playing = it.result.image.asDrawable(context.resources) as? Animatable },
            modifier = modifier.alpha(alpha),
        )
    } else {
        Box(modifier = modifier.alpha(alpha), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.accela_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(0.52f).alpha(0.92f),
            )
        }
    }
}

/** The Lain hero: native GIF art sitting directly on the stage (no frame, no chrome). */
@Composable
fun LainHero(
    gifRes: Int,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    borderColor: Color = LocalAccelaColors.current.frameHairline,
    glowColor: Color = LocalAccelaColors.current.glowRose,
    glowAlpha: Float = 0.34f,
    dimmed: Boolean = false,
    contentScale: ContentScale = ContentScale.Fit,
    shape: RoundedCornerShape = WindowShape,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    // GIFs are native art: no frame, no rounded window, no glow box around them. Transparent GIFs
    // sit directly on the app surface and blend into it.
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        LainGif(
            gifRes = gifRes,
            animated = animated,
            contentScale = contentScale,
            alpha = if (dimmed) 0.6f else 1f,
            modifier = Modifier.fillMaxSize(),
        )
        if (overlay != null) overlay()
    }
}

/** ACCELA wordmark PNG (rose, wine shadow) — designed for black. */
@Composable
fun AccelaWordmark(
    modifier: Modifier = Modifier,
    height: Dp = 54.dp,
    mono: Boolean = false,
) {
    Image(
        painter = painterResource(if (mono) R.drawable.accela_wordmark_mono else R.drawable.accela_wordmark),
        contentDescription = "ACCELA",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height),
    )
}

/** `ENTER THE WIRED` tagline PNG (Trixie). */
@Composable
fun EnterTheWired(
    modifier: Modifier = Modifier,
    height: Dp = 13.dp,
    alpha: Float = 0.9f,
) {
    Image(
        painter = painterResource(R.drawable.enter_the_wired),
        contentDescription = "Enter The Wired",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height).alpha(alpha),
    )
}

/** Small Lain portrait tile (placeholder for covers / empty states). */
@Composable
fun LainTile(
    gifRes: Int,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    animated: Boolean = true,
    background: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .heroGlow(LocalAccelaColors.current.glowRose, alpha = 0.24f),
        contentAlignment = Alignment.Center,
    ) {
        LainGif(
            gifRes = gifRes,
            animated = animated,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
