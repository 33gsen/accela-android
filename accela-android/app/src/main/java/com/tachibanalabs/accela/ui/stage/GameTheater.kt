package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.community.CommunityVerdict
import com.tachibanalabs.accela.ui.state.CommunityFocus
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import android.content.Context
import android.net.ConnectivityManager
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.dockPadding
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Main display of the Thor while something downloads and the Companion is on: the game, as large as the
 * screen. The Companion has the download (how much, how fast, what step, cancel) and this has what the
 * Companion leaves out, so the two never show the same thing.
 */

/** What the running (or just finished) job is about. */
internal data class TheaterGame(val appId: String?, val name: String, val failed: Boolean)

@Composable
internal fun GameTheater(
    game: TheaterGame,
    upNext: List<QueueJob>,
    /** How the game runs for other people, and the way to all they said. */
    community: CommunityFocus?,
    onOpenCommunity: () -> Unit,
    /** To Home's games, while this goes on. */
    onBrowse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenConsole: () -> Unit,
    onPickZip: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = game,
        contentKey = { stageGameKey(it.appId, it.name) },
        transitionSpec = { fadeIn(tween(if (reduced) 90 else 700)) togetherWith fadeOut(tween(if (reduced) 60 else 500)) },
        label = "theater",
        modifier = Modifier.fillMaxSize().background(Color.Black),
    ) { shown ->
        var media by remember { mutableStateOf(GameMediaRepository.peek(shown.appId)) }
        LaunchedEffect(shown.appId, AppText.language) { GameMediaRepository.load(shown.appId)?.let { media = it } }
        val store = rememberStoreItem(shown.appId)
        // It begins with the art Home shows the game with.
        val photos = remember(media, shown.appId, store) {
            (listOfNotNull(store?.heroUrl) + media?.screenshots.orEmpty()).ifEmpty { listOfNotNull(media?.backdropUrl ?: steamHeaderOf(shown.appId)) }
        }
        val trailer = rememberTrailer(media?.trailerUrl.takeUnless { shown.failed })
        val haptics = LocalAccelaHaptics.current

        Box(modifier = Modifier.fillMaxSize()) {
            TheaterMedia(photos, trailer, drained = shown.failed)
            Box(
                modifier = Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.24f to Color.Transparent))
                    drawRect(Brush.verticalGradient(0.40f to Color.Transparent, 0.74f to Color.Black.copy(alpha = 0.70f), 1f to Color.Black.copy(alpha = 0.95f)))
                },
            )
            Box(Modifier.align(Alignment.TopStart).accelaTopInset().padding(LocalSideInsets.current.rail).padding(20.dp)) { BackToGames(onBrowse) }
            Row(
                modifier = Modifier.align(Alignment.TopEnd).accelaTopInset().padding(LocalSideInsets.current.rail).padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(visible = trailer?.onScreen == true, enter = fadeIn(), exit = fadeOut()) {
                    val muted = trailer?.muted != false
                    TheaterButton(
                        if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        if (muted) tr("Turn the sound on", "Ligar o som") else tr("Turn the sound off", "Desligar o som"),
                    ) {
                        haptics.perform(if (muted) AccelaHaptic.ToggleOn else AccelaHaptic.ToggleOff)
                        trailer?.mute(!muted)
                    }
                }
                TheaterMenu(onOpenQueue, onOpenConsole, onPickZip)
            }
            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .dockPadding()
                    .padding(LocalSideInsets.current.rail)
                    .padding(horizontal = 28.dp)
                    .padding(bottom = 18.dp),
            ) {
                val wide = maxWidth >= 600.dp
                val about: @Composable (Modifier) -> Unit = { m -> TheaterText(shown.name, store?.tags.orEmpty(), community?.takeIf { it.appId == shown.appId }, onOpenCommunity, media?.description, reduced, m) }
                if (wide) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        about(Modifier.weight(1f))
                        UpNext(upNext, onOpenQueue)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        about(Modifier.fillMaxWidth())
                        UpNext(upNext, onOpenQueue)
                    }
                }
            }
        }
    }
}

@Composable
private fun TheaterText(name: String, tags: List<String>, community: CommunityFocus?, onOpenCommunity: () -> Unit, description: String?, reduced: Boolean, modifier: Modifier) {
    val enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(420)) + slideInVertically(tween(420, easing = EmphasizedDecelerate)) { it / 3 }
    Column(modifier = modifier) {
        AnimatedVisibility(visible = tags.isNotEmpty(), enter = enter) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                tags.forEach { QuietChip(it) }
            }
        }
        Text(
            text = name,
            style = MaterialTheme.typography.displayMedium.copy(fontSize = 46.sp, lineHeight = 49.sp, letterSpacing = (-1.2).sp),
            fontWeight = FontWeight.Black,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        // One thing under the name: what people say of it, or what it is about when nobody said.
        CommunityVerdict(community, onOpenCommunity, Modifier.padding(top = 10.dp).widthIn(max = 460.dp))
        val said = community?.state?.game?.verdict != null
        AnimatedVisibility(visible = !said && !description.isNullOrBlank(), enter = enter) {
            Text(
                text = description.orEmpty().replace('\n', ' '),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp).widthIn(max = 580.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Up next
// ---------------------------------------------------------------------------------------------

private const val NEXT_SHOWN = 3

@Composable
private fun UpNext(jobs: List<QueueJob>, onOpen: () -> Unit) {
    AnimatedVisibility(visible = jobs.isNotEmpty(), enter = fadeIn(tween(320)), exit = fadeOut(tween(200))) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.expressiveClickable(shape = RoundedCornerShape(20.dp), onClickLabel = tr("Open the queue", "Abrir a fila"), onClick = onOpen).padding(4.dp),
        ) {
            val more = jobs.size - NEXT_SHOWN
            Text(
                text = if (more > 0) tr("Up next · $more more", "A seguir · mais $more") else tr("Up next", "A seguir"),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.78f),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { jobs.take(NEXT_SHOWN).forEach { NextCover(it) } }
        }
    }
}

@Composable
private fun NextCover(job: QueueJob) {
    val c = MaterialTheme.colorScheme
    val art = rememberStoreItem(job.appId)?.posterUrl ?: steamHeaderOf(job.appId)
    Box(
        modifier = Modifier.size(72.dp, 108.dp).clip(RoundedCornerShape(16.dp)).background(c.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            AsyncImage(model = art, contentDescription = job.titleLabel, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                job.titleLabel,
                style = MaterialTheme.typography.labelMedium,
                color = c.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------------------------

@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TheaterButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Black.copy(alpha = 0.50f), contentColor = Color.White),
    ) { Icon(icon, contentDescription = label) }
}

/** Leaves the download where it is and goes to Home's games. Over art of any colour. */
@Composable
internal fun BackToGames(onClick: () -> Unit) {
    val haptics = LocalAccelaHaptics.current
    TheaterButton(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back to the games", "Voltar aos jogos")) {
        haptics.perform(AccelaHaptic.Tap)
        onClick()
    }
}

@Composable
private fun TheaterMenu(onOpenQueue: () -> Unit, onOpenConsole: () -> Unit, onPickZip: () -> Unit) {
    val haptics = LocalAccelaHaptics.current
    var open by remember { mutableStateOf(false) }
    Box {
        TheaterButton(Icons.Rounded.MoreHoriz, tr("More", "Mais")) {
            haptics.perform(AccelaHaptic.Expand)
            open = true
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            @Composable
            fun entry(icon: ImageVector, label: String, action: () -> Unit) = DropdownMenuItem(
                leadingIcon = { Icon(icon, contentDescription = null) },
                text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                onClick = {
                    open = false
                    haptics.perform(AccelaHaptic.Tap)
                    action()
                },
            )
            entry(Icons.AutoMirrored.Rounded.QueueMusic, tr("Queue", "Fila"), onOpenQueue)
            entry(Icons.Rounded.FolderZip, tr("Add a .zip", "Adicionar um .zip"), onPickZip)
            entry(Icons.Rounded.Terminal, tr("Console", "Console"), onOpenConsole)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Trailer and photos
// ---------------------------------------------------------------------------------------------

private const val PHOTO_MS = 7_000L
private const val LOAD_MS = 8_000L

/** Not zero: a view that isn't drawn at all never gets the surface the video needs to begin. */
private const val HIDDEN = 0.01f

/** Where a trailer of this length begins to show the game. Unknown and short ones play whole. */
internal fun trailerStart(durationMs: Long): Long = if (durationMs < 30_000L) 0L else (durationMs / 6).coerceAtMost(15_000L)

/** The trailer, silent until asked, taking turns with the photos. */
@Stable
@OptIn(UnstableApi::class)
internal class TheaterTrailer(context: Context, url: String) {
    /** It has a picture and it is its turn. */
    var onScreen by mutableStateOf(false)
        private set
    var muted by mutableStateOf(true)
        private set
    var aspect by mutableFloatStateOf(16f / 9f)
        private set
    private var ended by mutableStateOf(false)
    var failed by mutableStateOf(false)
        private set
    private var turn by mutableStateOf(false)
    private var ready by mutableStateOf(false)

    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        // It shares the connection with the download: HD is plenty for this.
        trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(1280, 720).setMaxVideoBitrate(3_500_000).build()
        volume = 0f
        addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (turn) onScreen = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                ended = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY) ready = true
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        })
        setMediaItem(MediaItem.fromUri(url))
        prepare()
    }

    /** Other apps only go quiet when the user asks to hear this one. */
    fun mute(value: Boolean) {
        muted = value
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            !value,
        )
        player.volume = if (value) 0f else 1f
    }

    /** Plays once. It skips the opening, which is nearly always logos on black. */
    suspend fun play() {
        // Slow to load: the photos go on, and it is asked again after them.
        withTimeoutOrNull(LOAD_MS) { snapshotFlow { ready || failed }.first { it } }
        if (failed || !ready) return
        turn = true
        ended = false
        player.seekTo(trailerStart(player.duration))
        player.play()
        try {
            snapshotFlow { ended || failed }.first { it }
        } finally {
            turn = false
            onScreen = false
        }
    }

    fun setActive(active: Boolean) {
        if (active && turn) player.play() else player.pause()
    }
}

/**
 * Null when there is none, with reduced motion, and on a connection that is paid by the byte: nobody
 * asked for that video.
 */
@Composable
private fun rememberTrailer(url: String?): TheaterTrailer? {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val allowed = remember(url) {
        val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { network?.isActiveNetworkMetered == false }.getOrDefault(false)
    }
    val trailer = remember(url, reduced, allowed) { if (url == null || reduced || !allowed) null else TheaterTrailer(context, url) }
    DisposableEffect(trailer) { onDispose { trailer?.player?.release() } }
    return trailer
}

@Composable
private fun TheaterMedia(photos: List<String>, trailer: TheaterTrailer?, drained: Boolean) {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active by rememberUpdatedState(surfaceVisible() && resumed.isAtLeast(Lifecycle.State.RESUMED))
    var index by remember(photos) { mutableIntStateOf(0) }
    fun request(url: String) = ImageRequest.Builder(context).data(url).size(1920, 1080).crossfade(false).build()

    LaunchedEffect(trailer, active) { trailer?.setActive(active) }
    LaunchedEffect(trailer, photos, reduced) {
        if (reduced) return@LaunchedEffect
        while (true) {
            snapshotFlow { active }.first { it }
            trailer?.play()
            if (photos.size < 2 && (trailer == null || trailer.failed)) awaitCancellation()
            // The one under the trailer was already seen: the first one now is the next.
            repeat(photos.size.coerceAtLeast(1)) {
                delay(PHOTO_MS)
                snapshotFlow { active }.first { it }
                if (photos.size > 1) {
                    val next = (index + 1) % photos.size
                    if (context.imageLoader.execute(request(photos[next])) is SuccessResult) index = next
                }
            }
        }
    }
    val saturation by animateFloatAsState(if (drained) 0.06f else 1f, if (reduced) snap() else tween(1100), label = "theater-colour")
    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
        val photo = photos.getOrNull(index)
        if (photo == null) {
            // A zip from somewhere else: no art to show, so it is hers.
            StageLain(gifRes = R.raw.fauux_cables, contentScale = ContentScale.Fit, modifier = Modifier.align(Alignment.TopEnd).fillMaxSize(0.92f))
        } else {
            Crossfade(targetState = photo, animationSpec = if (reduced) snap() else tween(1200), label = "theater-photo") { url ->
                val drift = remember { Animatable(0f) }
                LaunchedEffect(url) { if (!reduced) drift.animateTo(1f, tween((PHOTO_MS + 1_400).toInt(), easing = LinearEasing)) }
                AsyncImage(
                    model = remember(url) { request(url) },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = if (saturation < 1f) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) }) else null,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 1f + 0.06f * drift.value
                        scaleY = scaleX
                    },
                )
            }
        }
        if (trailer != null) {
            val shown by animateFloatAsState(if (trailer.onScreen) 1f else HIDDEN, tween(900), label = "theater-trailer")
            BoxWithConstraints(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown }, contentAlignment = Alignment.Center) {
                val cover = maxOf(maxWidth, maxHeight * trailer.aspect)
                AndroidView(
                    factory = { TextureView(it).also(trailer.player::setVideoTextureView) },
                    modifier = Modifier.requiredSize(cover, cover / trailer.aspect),
                )
            }
        }
    }
}
