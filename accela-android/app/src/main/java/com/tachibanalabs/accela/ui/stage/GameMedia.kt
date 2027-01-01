@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.stage

import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.view.TextureView
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.tachibanalabs.accela.ui.theme.readable
import kotlinx.coroutines.delay
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.LinkCopy
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Extra media for a game focused on the Companion, fetched from Steam's public `appdetails`
 * endpoint (same AppID the Hubcap manifest uses; no API key). Gives us a short description,
 * screenshots (alternate artwork) and a trailer URL when available. Tolerant: any failure just
 * falls back to the Hubcap/cover art we already have.
 */
data class GameMedia(
    val description: String? = null,
    val screenshots: List<String> = emptyList(),
    val trailerUrl: String? = null,
    val backdropUrl: String? = null,
)

object GameMediaRepository {
    private const val BASE = "https://store.steampowered.com/api/appdetails"
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }
    private val cache = ConcurrentHashMap<String, GameMedia>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun keyOf(appId: String?, language: AppLanguage): String? {
        val id = appId?.trim().orEmpty()
        if (id.isEmpty()) return null
        return "$id:${if (language == AppLanguage.PT_BR) "portuguese" else "english"}"
    }

    /** What an earlier visit already fetched (memory only): a game opened again is complete at once. */
    fun peek(appId: String?, language: AppLanguage = AppText.language): GameMedia? = keyOf(appId, language)?.let { cache[it] }

    /** A game Steam doesn't have. */
    fun know(id: String, media: GameMedia) = AppLanguage.entries.forEach { language -> keyOf(id, language)?.let { cache[it] = media } }

    /** Tolerant fetch; returns null when Steam has no entry / network fails. Never throws. */
    suspend fun load(appId: String?, language: AppLanguage = AppText.language): GameMedia? {
        val key = keyOf(appId, language) ?: return null
        val (id, lang) = key.split(':')
        val cc = if (language == AppLanguage.PT_BR) "br" else "us"
        cache[key]?.let { return it }
        if (key in failed || !id.all { it.isDigit() }) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$BASE?appids=$id&l=$lang&cc=$cc")
                    .header("Accept", "application/json")
                    .header("User-Agent", "ACCELA-Android/1.2 (Steam media)")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body?.string().orEmpty()
                    parse(body, id)
                }
            }.getOrNull().also { media ->
                if (media != null) cache[key] = media else failed += key
            }
        }
    }

    private fun parse(body: String, appId: String): GameMedia? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val entry = root[appId]?.jsonObject ?: return null
        if (entry["success"]?.jsonPrimitive?.booleanOrNull == false) return null
        val data = entry["data"]?.jsonObject ?: return null

        val description = data["short_description"]?.jsonPrimitive?.contentOrNull
            ?.let(::cleanHtml)
            ?.takeIf { it.isNotBlank() }

        val backdrop = listOf("background_raw", "background", "header_image")
            .firstNotNullOfOrNull { key -> data[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") } }

        val screenshots = data["screenshots"]?.jsonArray?.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            (obj["path_full"]?.jsonPrimitive?.contentOrNull ?: obj["path_thumbnail"]?.jsonPrimitive?.contentOrNull)
                ?.takeIf { it.startsWith("http") }
        }?.distinct()?.take(8).orEmpty()

        val movie = data["movies"]?.jsonArray?.firstOrNull()?.jsonObject
        fun movieUrl(key: String): String? = movie?.get(key)?.jsonObject
            ?.let { obj -> listOf("480", "max").firstNotNullOfOrNull { q -> obj[q]?.jsonPrimitive?.contentOrNull } }
            ?.takeIf { it.startsWith("http") }
        // Steam currently serves trailers as HLS/DASH (no mp4/webm for many apps); Android's
        // MediaPlayer/VideoView handles HLS (m3u8) natively, so prefer mp4/webm then HLS.
        val trailer = movieUrl("mp4") ?: movieUrl("webm")
            ?: movie?.get("hls_h264")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
            ?: movie?.get("dash_h264")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }

        return GameMedia(
            description = description,
            screenshots = screenshots,
            trailerUrl = trailer,
            backdropUrl = backdrop,
        )
    }

    private fun cleanHtml(raw: String): String = raw
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

/** Accent derived from the focused cover/artwork so each game tints the Companion. */
data class CoverPalette(val accent: Color, val onAccent: Color)

object CoverPaletteRepository {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }
    private val cache = ConcurrentHashMap<String, CoverPalette>()
    private val failed = ConcurrentHashMap.newKeySet<String>()

    /** Already-extracted palette for [url] (memory cache only; never blocks or hits the network). */
    fun peek(url: String?): CoverPalette? = url?.trim()?.takeIf { it.isNotEmpty() }?.let { cache[it] }

    suspend fun load(url: String?): CoverPalette? {
        val key = url?.trim().orEmpty()
        if (key.isEmpty() || !key.startsWith("http")) return null
        cache[key]?.let { return it }
        if (key in failed) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(key).header("User-Agent", "ACCELA-Android/1.2").build()
                val bytes = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    response.body?.bytes()
                }
                if (bytes == null || bytes.isEmpty()) return@runCatching null
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
                val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, 48, 48, true)
                val pixels = IntArray(48 * 48)
                scaled.getPixels(pixels, 0, 48, 0, 0, 48, 48)
                if (scaled !== bitmap) scaled.recycle()
                bitmap.recycle()
                paletteFromPixels(pixels)
            }.getOrNull().also { palette ->
                if (palette != null) cache[key] = palette else failed += key
            }
        }
    }

    private fun paletteFromPixels(pixels: IntArray): CoverPalette? {
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var wSum = 0.0
        var fallbackR = 0.0
        var fallbackG = 0.0
        var fallbackB = 0.0
        var fallbackN = 0.0
        for (pixel in pixels) {
            val r = AndroidColor.red(pixel) / 255f
            val g = AndroidColor.green(pixel) / 255f
            val b = AndroidColor.blue(pixel) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            if (lum <= 0.06f || lum >= 0.94f) continue
            fallbackR += r; fallbackG += g; fallbackB += b; fallbackN += 1.0
            val sat = if (max > 0f) (max - min) / max else 0f
            if (sat < 0.22f) continue
            // Favor saturated, mid-bright tones over blown highlights / shadows.
            val w = sat * (1f - kotlin.math.abs(lum - 0.52f)).coerceAtLeast(0.1f)
            rSum += r * w; gSum += g * w; bSum += b * w; wSum += w
        }
        val colorInt = when {
            wSum > 0.5 -> AndroidColor.rgb(
                ((rSum / wSum) * 255f).toInt().coerceIn(0, 255),
                ((gSum / wSum) * 255f).toInt().coerceIn(0, 255),
                ((bSum / wSum) * 255f).toInt().coerceIn(0, 255),
            )
            fallbackN > 0 -> AndroidColor.rgb(
                ((fallbackR / fallbackN) * 255f).toInt().coerceIn(0, 255),
                ((fallbackG / fallbackN) * 255f).toInt().coerceIn(0, 255),
                ((fallbackB / fallbackN) * 255f).toInt().coerceIn(0, 255),
            )
            else -> return null
        }
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(colorInt, hsv)
        hsv[1] = hsv[1].coerceAtLeast(0.46f)
        hsv[2] = hsv[2].coerceIn(0.62f, 0.86f)
        val boosted = AndroidColor.HSVToColor(hsv)
        val accent = Color(boosted)
        val lum = (0.299f * AndroidColor.red(boosted) + 0.587f * AndroidColor.green(boosted) + 0.114f * AndroidColor.blue(boosted)) / 255f
        val onAccent = if (lum > 0.58f) Color(0xFF1A1014) else Color.White
        return CoverPalette(accent, onAccent)
    }
}

/**
 * In-window trailer player (ExoPlayer/HLS rendered into a TextureView so it works and is visible
 * inside the Companion's Presentation window — no Dialog, no SurfaceView overlay problems).
 * Has play/pause, progress, mute, replay and an external "Open in browser" fallback on error.
 */
@Composable
fun TrailerOverlay(
    url: String,
    title: String,
    accent: Color,
    onAccent: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalAccelaHaptics.current
    val reduced = rememberReducedMotion()
    var failed by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED) {
                    ended = true
                    playing = false
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                playing = false
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }
    LaunchedEffect(player) {
        while (true) {
            runCatching {
                positionMs = player.currentPosition.coerceAtLeast(0L)
                durationMs = player.duration.takeIf { it > 0L } ?: 0L
            }
            delay(350)
        }
    }
    val togglePlay: () -> Unit = {
        if (ended) {
            player.seekTo(0L)
            ended = false
        }
        if (player.isPlaying) player.pause() else player.play()
    }
    // The window decides: the video takes all the width it can while bar and controls stay visible.
    Column(
        modifier = modifier.fillMaxSize().background(Color.Black).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            FilledTonalIconButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onDismiss()
                },
                modifier = Modifier.size(48.dp),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = tr("Close trailer", "Fechar trailer"))
            }
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            if (failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    StageLain(gifRes = R.raw.fauux_eye, modifier = Modifier.size(112.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = tr("The trailer didn't play here", "O trailer não tocou aqui"),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(14.dp))
                    var copied by remember(url) { mutableStateOf(false) }
                    FilledTonalButton(
                        onClick = {
                            haptics.perform(AccelaHaptic.Tap)
                            if (!context.openLink(url)) {
                                copyText(context, url)
                                copied = true
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(if (copied) LinkCopy.copied() else tr("Open in browser", "Abrir no navegador")) }
                }
            } else {
                Box(
                    modifier = Modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp)).background(Color.Black)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = if (playing) tr("Pause", "Pausar") else tr("Play", "Reproduzir"),
                            onClick = togglePlay,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            TextureView(ctx).apply { player.setVideoTextureView(this) }
                        },
                        update = { view -> player.setVideoTextureView(view) },
                    )
                    if (buffering) {
                        LoadingIndicator(modifier = Modifier.size(64.dp), color = accent.readable())
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !playing && !buffering,
                        enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(140)) + scaleIn(AccelaMotion.pop, initialScale = 0.6f),
                        exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.8f),
                    ) {
                        Box(
                            modifier = Modifier.size(84.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (ended) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = onAccent,
                                modifier = Modifier.size(42.dp),
                            )
                        }
                    }
                }
            }
        }
        if (!failed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        togglePlay()
                    },
                    modifier = Modifier.size(52.dp),
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent, contentColor = onAccent),
                ) {
                    Icon(
                        when {
                            ended -> Icons.Rounded.Replay
                            playing -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = when {
                            ended -> tr("Replay", "Repetir")
                            playing -> tr("Pause", "Pausar")
                            else -> tr("Play", "Reproduzir")
                        },
                    )
                }
                val time = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                Text(text = formatTrailerTime(positionMs), style = time, color = Color.White.copy(alpha = 0.86f))
                LinearWavyProgressIndicator(
                    progress = { if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.weight(1f).height(12.dp),
                    color = accent.readable(),
                    trackColor = Color.White.copy(alpha = 0.18f),
                    amplitude = { if (!playing || reduced) 0f else 1f },
                )
                Text(text = formatTrailerTime(durationMs), style = time, color = Color.White.copy(alpha = 0.86f))
                FilledTonalIconButton(
                    onClick = {
                        muted = !muted
                        haptics.perform(if (muted) AccelaHaptic.ToggleOff else AccelaHaptic.ToggleOn)
                        player.volume = if (muted) 0f else 1f
                    },
                    modifier = Modifier.size(48.dp),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (muted) tr("Unmute", "Ativar som") else tr("Mute", "Silenciar"),
                    )
                }
            }
        }
    }
}

private fun formatTrailerTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = total / 60L
    val seconds = total % 60L
    return "%d:%02d".format(minutes, seconds)
}
