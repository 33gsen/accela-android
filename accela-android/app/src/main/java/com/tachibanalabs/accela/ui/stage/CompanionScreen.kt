@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.stage

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import com.tachibanalabs.accela.data.SteamStoreRepository
import com.tachibanalabs.accela.ui.components.LocalDockInsets
import com.tachibanalabs.accela.ui.components.LocalPageEntrance
import com.tachibanalabs.accela.ui.components.PageEntrance
import com.tachibanalabs.accela.ui.components.play
import com.tachibanalabs.accela.ui.components.LocalSingleScreen
import com.tachibanalabs.accela.ui.components.ArrivingArt
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.community.CommunityPage
import com.tachibanalabs.accela.ui.community.CommunitySheet
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.CommunityFocus
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/**
 * Companion — the second screen, and the same scenes embedded on the main display.
 *
 * The host owns what is shared by every scene (game media, photo in focus, colours, backdrop,
 * lightbox, trailer) and how one scene becomes the next; the scenes themselves are in
 * FocusMoment, DepotsMoment, JobMoments and IdleMoment. Each scene draws a frozen
 * [CompanionScene], and while the *same game* moves from focus to download to result its photo,
 * title and Lain travel between scenes instead of being replaced.
 *
 * Same state as the main screen; actions reach the same controller through [PalcoActions].
 */
@Composable
fun CompanionScreen(
    state: PalcoUiState,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") hostLabel: String? = null,
    onClose: (() -> Unit)? = null,
    /** Shown inside the main display (Home job workspace / amplified detail): no brand bar. */
    embedded: Boolean = false,
    /** Back affordance of the amplified detail. */
    onBack: (() -> Unit)? = null,
    /**
     * Single-screen phone hooks (embedded only): confirm-before-cancel, the queue sheet and
     * leaving the result. When null the shared [PalcoActions] are used and the scene asks for
     * confirmation itself.
     */
    onCancelJob: (() -> Unit)? = null,
    onOpenQueue: (() -> Unit)? = null,
    onDismissResult: (() -> Unit)? = null,
    /** Who starts the Hubcap download (the Search detail hands off to Home). */
    onDownloadHubcap: ((PalcoHubcapFocus) -> Unit)? = null,
    /** Room the content leaves at the sides; the backdrop still reaches the edges. */
    sideInsets: PaddingValues = PaddingValues(0.dp),
    /** The art goes on behind the dock; everything else stays above it. */
    overDock: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val phone = embedded && LocalSingleScreen.current

    val moment = companionMomentOf(state)
    val appId = stageAppIdOf(state, moment)
    val title = stageTitleOf(state, moment)
    val gameKey = stageGameKey(appId, title)
    // At full size when Steam said where that is. Not a moment later: the gallery would be built again.
    // The gallery's photos are 16:9, and so is one of the game's own pictures: there the title isn't cut.
    val large = remember(appId, moment.isFocus) { SteamStoreRepository.peek(appId)?.let { if (moment.isFocus) it.sceneUrl ?: it.headerUrl else it.headerUrl } }
    val cover = large ?: when (moment) {
        CompanionMoment.HUBCAP -> state.hubcapFocus?.headerUrl
        CompanionMoment.LIBRARY -> state.libraryFocus?.headerUrl
        CompanionMoment.DEPOTS -> state.depots?.headerUrl
        else -> null
    }?.takeIf { it.isNotBlank() } ?: steamHeaderOf(appId)

    // Steam appdetails (description, screenshots, trailer), kept while the same game goes through
    // focus → depots → download → result. A game seen before has it from the first frame: arriving one
    // frame later, it rebuilt the gallery and the actions in the middle of the page's entrance.
    var media by remember(appId) { mutableStateOf(GameMediaRepository.peek(appId)) }
    var mediaLoading by remember(appId) { mutableStateOf(appId != null && media == null) }
    LaunchedEffect(appId, AppText.language) {
        mediaLoading = appId != null && GameMediaRepository.peek(appId) == null
        media = if (appId != null) GameMediaRepository.load(appId, AppText.language) else null
        mediaLoading = false
    }
    val gallery = remember(cover, media) { (listOfNotNull(cover) + media?.screenshots.orEmpty()).distinct() }
    var mediaIndex by remember(gameKey) { mutableIntStateOf(0) }
    val photoIndex = mediaIndex.coerceIn(0, (gallery.size - 1).coerceAtLeast(0))
    val photo = gallery.getOrNull(photoIndex)
    val backdrop = if (photoIndex == 0) media?.backdropUrl ?: photo else photo

    // Picked on the main display: the backdrop turns into the new game's and the page fills in over it.
    val arrival = if (embedded) null else PalcoBridge.arrival.collectAsState().value
    val arriving = remember(arrival, reduced) { if (arrival == null || reduced) null else PageEntrance({ 1f }, Animatable(0f), { false }, null) }
    LaunchedEffect(arriving) { arriving?.play() }

    // Until something of the page wears its colour, it is free to change at once.
    val opening = if (embedded) LocalPageEntrance.current else arriving
    val unseen by remember(opening, reduced) { derivedStateOf { opening != null && !reduced && !opening.coloured } }

    val colors = rememberStageColors(
        source = photo?.takeIf { it.startsWith("http") } ?: backdrop?.takeIf { it.startsWith("http") },
        owner = gameKey,
        reduced = reduced,
        unseen = unseen,
    )
    // The room goes red with an error; the game's own accent stays on the buttons.
    val glow = animateColorAsState(
        targetValue = if (moment == CompanionMoment.ERROR) c.errorContainer else colors.target,
        animationSpec = if (reduced || (unseen && embedded)) snap() else tween(720, easing = FastOutSlowInEasing),
        label = "stage-glow",
    )

    var trailer by remember { mutableStateOf<TrailerRequest?>(null) }
    var lightbox by remember { mutableStateOf<LightboxRequest?>(null) }
    LaunchedEffect(gameKey) {
        // Moving on to another game closes what belonged to the previous one.
        if (trailer?.gameKey != gameKey) trailer = null
        if (lightbox?.gameKey != gameKey) lightbox = null
    }

    // With two screens the one with the game says it, not the one with the download.
    val community = if (moment.isFocus) state.community else state.jobCommunity?.takeIf { embedded }
    var reports by remember { mutableStateOf<ReportsRequest?>(null) }
    LaunchedEffect(appId, moment) { if (moment == CompanionMoment.HUBCAP) PalcoActions.onLook(appId) }
    LaunchedEffect(community?.appId) { community?.let { PalcoActions.community.open(it.appId) } }
    LaunchedEffect(gameKey, community == null) {
        if (community == null || reports?.gameKey != gameKey) reports = null
    }

    val store = rememberStoreItem(appId)
    val scene = remember(moment, state, media, mediaLoading, gallery, photoIndex, store) {
        CompanionScene(
            moment = moment,
            id = stageSceneId(state, moment),
            gameKey = gameKey,
            state = state,
            media = media,
            mediaLoading = mediaLoading,
            gallery = gallery,
            selectedIndex = photoIndex,
            store = store,
        )
    }

    val cancel by rememberUpdatedState(onCancelJob ?: { PalcoActions.onCancelJob() })
    val openQueue by rememberUpdatedState(onOpenQueue)
    val dismiss by rememberUpdatedState(onDismissResult ?: { PalcoActions.onDismissResult() })
    val download by rememberUpdatedState(onDownloadHubcap ?: { PalcoActions.onDownloadHubcap(it) })
    val selectPhoto by rememberUpdatedState<(Int) -> Unit> { mediaIndex = it }
    val openPhoto by rememberUpdatedState<(Int) -> Unit> { if (gallery.isNotEmpty()) lightbox = LightboxRequest(gameKey, title, gallery, it) }
    val playTrailer by rememberUpdatedState<(String) -> Unit> { trailer = TrailerRequest(gameKey, title, it) }
    val openReports by rememberUpdatedState<(String?) -> Unit> { if (community?.state?.game != null) reports = ReportsRequest(gameKey, title, it, community) }
    val chrome = remember { StageChrome() }

    CompositionLocalProvider(LocalStageGifs provides state.gifsEnabled) {
        Surface(modifier = modifier.fillMaxSize(), color = if (embedded) c.background else Color.Black) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // Thor Screen-2 is 1240×1080 px = 538×468 dp: landscape ratio even though < 700 dp wide.
                val wide = maxWidth >= 480.dp && maxWidth > maxHeight
                val side = if (wide) 28.dp else 24.dp
                // The landscape game page scrolls: it runs to the bottom edge instead of being cut above it.
                val toBottom = phone && wide && onBack != null
                val isJob = embedded && (moment == CompanionMoment.PROCESSING || moment == CompanionMoment.SUCCESS || moment == CompanionMoment.ERROR)
                val arrangement = when {
                    phone -> if (wide) StageArrangement.PANORAMA else StageArrangement.TALL
                    else -> stageArrangementOf(maxWidth.value, maxHeight.value)
                }
                val lying = arrangement == StageArrangement.PANORAMA
                val picture = if (isJob && arrangement != StageArrangement.STAGE) rememberJobPicture(scene, lying) else null
                val words = remember(arrangement) { mutableStateOf(JobStage.Words) }
                val job = remember(isJob, arrangement, picture) { if (isJob && arrangement != StageArrangement.STAGE) JobStage(lying, picture, words) else null }
                val ctx = remember(embedded, phone, wide, onBack != null, onCancelJob != null, onOpenQueue != null, colors, job) {
                    StageContext(
                        embedded = embedded,
                        phone = phone,
                        wide = wide,
                        detailBar = onBack != null,
                        colors = colors,
                        chrome = chrome.takeIf { !embedded },
                        hostConfirmsCancel = onCancelJob != null,
                        onCancel = { cancel() },
                        onOpenQueue = if (onOpenQueue != null) ({ openQueue?.invoke() }) else null,
                        onDismiss = { dismiss() },
                        onDownload = { download(it) },
                        onSelectMedia = { selectPhoto(it) },
                        onOpenImage = { openPhoto(it) },
                        onPlayTrailer = { playTrailer(it) },
                        onOpenCommunity = { openReports(it) },
                        job = job,
                    )
                }
                val edge = when {
                    !embedded -> 18.dp
                    wide -> 22.dp
                    job != null -> 14.dp
                    else -> 20.dp
                }
                val dock = if (overDock) LocalDockInsets.current else PaddingValues(0.dp)
                if (job?.picture != null) {
                    JobArtwork(job, dock.calculateBottomPadding() + edge, drained = moment == CompanionMoment.ERROR, name = title) { openPhoto(photoIndex) }
                } else AmbientBackdrop(
                    url = backdrop,
                    glow = { glow.value },
                    reduced = reduced,
                )
                if (embedded) ArrivingArt()
                if (!embedded) IdleArt(visible = moment == CompanionMoment.IDLE)

                val covered = trailer != null || lightbox != null || (!embedded && reports != null)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (embedded) Modifier else Modifier.stageEntrance(reduced).windowInsetsPadding(WindowInsets.displayCutout))
                        .then(if (phone) Modifier.accelaTopInset() else Modifier)
                        // Nothing under a fullscreen photo or trailer should be reachable by TalkBack.
                        .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
                        .padding(dock)
                        .padding(sideInsets)
                        .padding(horizontal = side)
                        .padding(top = edge, bottom = if (toBottom) 0.dp else edge),
                ) {
                    if (!embedded) {
                        StageTopLine(scene, ctx, onClose)
                    } else if (onBack != null) {
                        FocusTopBar(onBack = onBack, source = sourceOf(moment), accent = colors.accent)
                        Spacer(Modifier.height(if (phone) 14.dp else 10.dp))
                    }
                    StageScenes(scene, ctx, reduced, travel = onBack == null, arriving = arriving?.let { arrival?.gameKey to it })
                }

                if (!embedded) {
                    CollapsedTitle(
                        title = chrome.collapsedTitle.takeIf { moment.isFocus },
                        onReturn = { chrome.onReturn() },
                        modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }

                // Phones: controls stay clear of the punch-hole, and system Back closes the overlay
                // first. The Presentation has no back dispatcher, hence the phone check.
                val overlayModifier = Modifier.fillMaxSize().then(if (phone) Modifier.accelaTopInset() else Modifier).padding(dock).padding(sideInsets)
                if (phone && trailer != null) BackHandler { trailer = null }
                StageOverlay(trailer) { request ->
                    TrailerOverlay(
                        url = request.url,
                        title = request.title,
                        accent = colors.accent,
                        onAccent = colors.onAccent,
                        onDismiss = { trailer = null },
                        modifier = overlayModifier,
                    )
                }
                StageOverlay(lightbox) { request ->
                    ImageLightbox(
                        title = request.title,
                        images = if (request.gameKey == gameKey) gallery.ifEmpty { request.images } else request.images,
                        initialIndex = request.index,
                        accent = colors.accent,
                        onDismiss = { lightbox = null },
                        onIndexChange = { if (request.gameKey == gameKey) mediaIndex = it },
                        modifier = overlayModifier,
                    )
                }
                if (!embedded) {
                    // The Presentation cannot open sheets: the same page takes the window instead.
                    StageOverlay(reports) { request ->
                        CommunityPage(
                            focus = community?.takeIf { it.appId == request.focus.appId } ?: request.focus,
                            title = request.title,
                            actions = PalcoActions.community,
                            accent = colors.accent,
                            initialReport = request.reportId,
                            onClose = { reports = null },
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.displayCutout)
                                .padding(start = side, end = side, top = 18.dp),
                        )
                    }
                }
            }
            if (embedded && community != null) {
                reports?.let { request ->
                    CommunitySheet(
                        focus = community,
                        title = request.title,
                        actions = PalcoActions.community,
                        accent = colors.accent,
                        initialReport = request.reportId,
                        onDismiss = { reports = null },
                    )
                }
            }
        }
    }
}

/** [focus] is what the page keeps drawing while it leaves, after the game itself moved on. */
private data class ReportsRequest(val gameKey: String?, val title: String, val reportId: String?, val focus: CommunityFocus)

private data class TrailerRequest(val gameKey: String?, val title: String, val url: String)

private data class LightboxRequest(val gameKey: String?, val title: String, val images: List<String>, val index: Int)

/**
 * Accent sampled from the photo in focus. The last good palette of a game is *held* while the next
 * one loads (and when it fails), so a swipe eases from colour to colour and never flashes back to
 * the theme.
 */
@Composable
internal fun rememberStageColors(source: String?, owner: String?, reduced: Boolean, unseen: Boolean = false): StageColors {
    val c = MaterialTheme.colorScheme
    var palette by remember { mutableStateOf(CoverPaletteRepository.peek(source)) }
    var paletteOwner by remember { mutableStateOf(if (palette != null) owner else null) }
    LaunchedEffect(source, owner) {
        val loaded = CoverPaletteRepository.peek(source) ?: if (!source.isNullOrBlank()) {
            // Fast swipes skip intermediate photos instead of decoding every one of them.
            if (!unseen) delay(120)
            CoverPaletteRepository.load(source)
        } else {
            null
        }
        val (next, nextOwner) = holdLastValue(palette, paletteOwner, loaded, owner)
        palette = next
        paletteOwner = nextOwner
    }
    val spec = if (reduced || unseen) snap<Color>() else tween<Color>(durationMillis = 720, easing = FastOutSlowInEasing)
    val target = palette?.accent ?: c.primary
    val accent = animateColorAsState(target, spec, label = "stage-accent")
    val onAccent = animateColorAsState(palette?.onAccent ?: c.onPrimary, spec, label = "stage-on-accent")
    val settled = rememberUpdatedState(target)
    return remember(accent, onAccent, settled) { StageColors(accent, onAccent, settled) }
}

/** The second screen lights up instead of appearing. Plays once, when the window opens. */
@Composable
private fun Modifier.stageEntrance(reduced: Boolean): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(if (reduced) 90 else 640, easing = EmphasizedDecelerate)) }
    return graphicsLayer {
        alpha = progress.value
        if (!reduced) {
            scaleX = 0.96f + 0.04f * progress.value
            scaleY = scaleX
        }
    }
}

private fun sourceOf(moment: CompanionMoment): FocusSource? = when (moment) {
    CompanionMoment.LIBRARY -> LibrarySource
    else -> null
}

// ---------------------------------------------------------------------------------------------
// Scenes
// ---------------------------------------------------------------------------------------------

@Composable
private fun StageScenes(
    scene: CompanionScene,
    ctx: StageContext,
    reduced: Boolean,
    travel: Boolean,
    /** The game that just came down, and how far its page is. */
    arriving: Pair<String?, PageEntrance>?,
) {
    if (travel) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val shared = this
            AnimatedContent(
                targetState = scene,
                contentKey = { it.id },
                transitionSpec = { stageTransition(reduced) },
                label = "companion-scene",
                modifier = Modifier.fillMaxSize(),
            ) { shown ->
                val morph = remember(shared, this) { StageMorph(shared, this) }
                CompositionLocalProvider(
                    LocalStageMorph provides morph,
                    LocalPageEntrance provides arriving?.second?.takeIf { shown.moment.isFocus && shown.gameKey == arriving.first },
                ) { SceneContent(shown, ctx) }
            }
        }
    } else {
        // The amplified detail has its own container transform around it: nothing travels inside.
        AnimatedContent(
            targetState = scene,
            contentKey = { it.id },
            transitionSpec = { stageTransition(reduced) },
            label = "detail-scene",
            modifier = Modifier.fillMaxSize(),
        ) { shown -> SceneContent(shown, ctx) }
    }
}

@Composable
private fun SceneContent(scene: CompanionScene, ctx: StageContext) {
    when (scene.moment) {
        CompanionMoment.IDLE -> IdleMoment(scene, ctx)
        CompanionMoment.HUBCAP -> HubcapMoment(scene, ctx)
        CompanionMoment.LIBRARY -> LibraryMoment(scene, ctx)
        CompanionMoment.DEPOTS -> DepotsMoment(scene, ctx)
        CompanionMoment.PROCESSING -> ProcessingMoment(scene, ctx)
        CompanionMoment.SUCCESS -> SuccessMoment(scene, ctx)
        CompanionMoment.ERROR -> ErrorMoment(scene, ctx)
    }
}

private fun AnimatedContentTransitionScope<CompanionScene>.stageTransition(reduced: Boolean): ContentTransform {
    // Photos bleed past the padding: never clip to the scene's bounds.
    val size = SizeTransform(clip = false)
    if (reduced) return fadeIn(tween(90)) togetherWith fadeOut(tween(60)) using size
    val transform = when (stageMotionOf(initialState.moment, initialState.gameKey, targetState.moment, targetState.gameKey)) {
        // The photo, title and orb do the moving; what surrounds them only fades.
        StageMotionKind.CONTINUE -> fadeIn(tween(300, delayMillis = 120)) togetherWith fadeOut(tween(160))
        StageMotionKind.ARRIVE ->
            (fadeIn(tween(320, delayMillis = 80)) + slideInVertically(AccelaMotion.morph()) { it / 10 }) togetherWith
                (fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.97f))
        StageMotionKind.REST ->
            (fadeIn(tween(360, delayMillis = 140)) + scaleIn(AccelaMotion.morphScale, initialScale = 1.03f)) togetherWith
                (fadeOut(tween(200)) + slideOutVertically(tween(260)) { it / 14 })
        StageMotionKind.BROWSE ->
            (fadeIn(tween(260, delayMillis = 60)) + slideInHorizontally(AccelaMotion.morph()) { it / 9 }) togetherWith
                (fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { -it / 14 })
        StageMotionKind.SWITCH ->
            (fadeIn(tween(300, delayMillis = 80)) + scaleIn(AccelaMotion.morphScale, initialScale = 0.96f)) togetherWith
                (fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 1.02f))
    }
    return transform using size
}

// ---------------------------------------------------------------------------------------------
// Top bar
// ---------------------------------------------------------------------------------------------

/**
 * What is going on, when the scene under it doesn't say it by itself: that it is paused, what comes next.
 * Most of the time there is nothing to say and the line isn't there.
 */
@Composable
private fun StageTopLine(scene: CompanionScene, ctx: StageContext, onClose: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val haptics = LocalAccelaHaptics.current
    // The rail already names the step being worked on, the headline how it ended, and a game's page its state.
    val status = stageStatusOf(scene).takeIf { scene.moment == CompanionMoment.DEPOTS || scene.state.mode == PalcoMode.PAUSED }
    val next = nextInQueue(scene.state.queue).takeIf { scene.moment == CompanionMoment.PROCESSING && !scene.state.gameOnTop }?.let {
        val more = waitingAfterNext(scene.state.queue)
        tr("Next: $it", "A seguir: $it") + if (more > 0) " +$more" else ""
    }
    // What was said last, so that what is leaving keeps its text.
    var lastStatus by remember { mutableStateOf(status) }
    var lastNext by remember { mutableStateOf(next) }
    if (status != null) lastStatus = status
    if (next != null) lastNext = next
    val enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(220, delayMillis = 60)) + expandVertically(AccelaMotion.morph())
    val exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(120)) + shrinkVertically(AccelaMotion.morph())
    AnimatedVisibility(visible = status != null || next != null || onClose != null, enter = enter, exit = exit) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp).heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(visible = status != null) { lastStatus?.let { StatusChip(it, ctx.colors.accent) } }
            AnimatedVisibility(visible = next != null, modifier = Modifier.weight(1f, fill = false)) { lastNext?.let { QuietChip(it) } }
            if (onClose != null) {
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onClose()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = c.surfaceContainerHigh.copy(alpha = 0.78f),
                        contentColor = c.onSurface,
                    ),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = tr("Close companion", "Fechar companion"))
                }
            }
        }
    }
}

/** A game's page scrolled past its title: the name floats over what is being read, with the way back to the photos. */
@Composable
private fun CollapsedTitle(title: String?, onReturn: () -> Unit, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    var last by remember { mutableStateOf(title) }
    if (title != null) last = title
    AnimatedVisibility(
        visible = title != null,
        enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(200)) + slideInVertically(AccelaMotion.morph()) { -it },
        exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(140)) + slideOutVertically(tween(200)) { -it },
        modifier = modifier,
    ) {
        Surface(shape = PillShape, color = c.surfaceContainerHigh, contentColor = c.onSurface, shadowElevation = 6.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = last.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GlidePill(tr("Photos", "Fotos"), Icons.Rounded.ExpandLess, onClick = onReturn)
            }
        }
    }
}
