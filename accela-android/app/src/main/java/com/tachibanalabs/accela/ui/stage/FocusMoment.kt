@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.FillFrom
import com.tachibanalabs.accela.ui.components.LocalPageEntrance
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.builtAfter
import com.tachibanalabs.accela.ui.components.fillsIn
import com.tachibanalabs.accela.ui.community.CommunityCard
import com.tachibanalabs.accela.ui.community.CommunityPill
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.dlc.DlcRow
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.ports.PlatformSwitch
import com.tachibanalabs.accela.ui.ports.PortCopy
import com.tachibanalabs.accela.ui.protection.ProtectionCopy
import com.tachibanalabs.accela.ui.ports.PortView
import com.tachibanalabs.accela.ui.state.PortStep
import com.tachibanalabs.accela.ui.runner.stageOpenLabel
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Game focus — what the second screen shows while you browse Search or the Library, and the
 * amplified detail on the main display (phone portrait/landscape, Thor wide).
 *
 * One editorial order everywhere: title → status + action → photos → About → community →
 * at a glance → trailer → sign-off. On the Companion the first view is a single *fold* that always fills the
 * display exactly (the photo takes whatever the title and the action leave), and the reading part
 * waits right below it: "About ⌄" glides there, the title then moves into the top bar and
 * "Photos ⌃" glides back.
 */

internal val LibrarySource: FocusSource get() = FocusSource(tr("Library", "Biblioteca"), Icons.Rounded.LibraryMusic)

/** Everything the focus composition draws, resolved from the scene (Hubcap or Library). */
private class FocusModel(
    /** Null for a game that isn't here yet: there is nothing to say about where it is. */
    val source: FocusSource?,
    val title: String,
    val fallbackRes: Int,
    val cta: FocusCta,
    val view: FocusCtaView,
    val fill: Float?,
    val enabled: Boolean,
    val onPrimary: () -> Unit,
    /** Quiet outlined chips beside the status: what kind of game it is, and the size of an installed one. */
    val metaChips: List<String>,
    /** The line under the status on the second screen (the "runs on Home" copy is for phones). */
    val stageCaption: String,
    /** What the smaller half of the action group does while "Update" holds the main spot. */
    val resting: FocusSide?,
    val onUpdateAction: (UpdateAction) -> Unit,
    val specs: List<FocusSpec>,
    /** The game also has Android versions: the page is about one of the two sides. */
    val port: PortView? = null,
    /** What an Android version puts beside its button, when it isn't the trailer. */
    val portSide: FocusSide? = null,
)

@Composable
internal fun HubcapMoment(scene: CompanionScene, ctx: StageContext) {
    val state = scene.state
    val focus = state.hubcapFocus ?: return
    // `downloaded` = genuinely installed in the Library (scan), never "manifest zip saved".
    val fetch = state.manifestFetch
    val mine = fetch?.takeIf { it.appId == focus.appId }
    val version = focus.version
    val port = focus.port
    val android = port?.takeIf { it.android }
    val cta = if (android != null) FocusCtaPolicy.android(android, focus.manifestAvailable, fetch)
    else FocusCtaPolicy.hubcap(focus.appId, focus.downloaded, focus.manifestAvailable, fetch, version.update)
    val view = when {
        android != null -> portCtaView(cta, android, mine)
        cta.isUpdate -> updateCtaView(cta, version)
        else -> hubcapCtaView(cta, mine, focus.sizeLabel, version).let {
            pcCtaView(it, cta, focus, embedded = ctx.embedded)
        }
    }
    val goOn: () -> Unit = {
        val step = android?.step
        when {
            step is PortStep.Get && step.content -> ctx.onDownload(focus)
            else -> PalcoActions.onPort(focus.appId, PortAction.MAIN)
        }
    }
    val confirmed by rememberUpdatedState { ctx.onDownload(focus) }
    LaunchedEffect(focus.appId) { PalcoActions.portConfirmed.collect { if (it == focus.appId) confirmed() } }
    val otherFetch = if (cta.isUpdate) version.held else fetch?.stage == PalcoManifestFetch.Stage.FETCHING && mine == null
    val onUpdateAction = updateHandler(version)
    GameFocusMoment(
        scene = scene,
        ctx = ctx,
        model = FocusModel(
            source = null,
            title = focus.name,
            fallbackRes = R.raw.fauux_lain,
            cta = cta,
            view = view,
            fill = FocusCtaPolicy.fill(
                cta,
                when {
                    cta.isUpdate -> version.update?.progress
                    mine != null -> mine.fraction
                    else -> (android?.step as? PortStep.Working)?.work?.fraction
                },
            ),
            enabled = FocusCtaPolicy.acceptsTap(cta, otherFetch),
            onPrimary = {
                when (cta) {
                    FocusCta.OPEN_LIBRARY -> PalcoActions.onOpenLibrary()
                    FocusCta.DOWNLOAD, FocusCta.RETRY -> when {
                        android == null -> ctx.onDownload(focus)
                        cta == FocusCta.DOWNLOAD && android.asks -> PalcoActions.onPort(focus.appId, PortAction.VERSIONS)
                        else -> goOn()
                    }
                    FocusCta.INSTALL, FocusCta.PLAY -> goOn()
                    FocusCta.UPDATE, FocusCta.UPDATE_FAILED -> version.update?.action?.let(onUpdateAction)
                    else -> Unit
                }
            },
            metaChips = scene.store?.tags.orEmpty(),
            stageCaption = when {
                cta.isUpdate -> updateStageCaption(cta, version, view)
                else -> view.caption
            },
            resting = FocusSide.LIBRARY,
            onUpdateAction = onUpdateAction,
            // Size, build and manifest are about a PC copy, and this game has none.
            specs = if (port?.only == true) emptyList() else hubcapSpecs(focus),
            port = port,
            portSide = android?.let { FocusCtaPolicy.androidSide(it, cta) },
        ),
    )
}

@Composable
internal fun LibraryMoment(scene: CompanionScene, ctx: StageContext) {
    val focus = scene.state.libraryFocus ?: return
    val size = focus.sizeBytes.takeIf { it > 0L }?.let(::fmtBytes)
    val extras = listOfNotNull(size)
    val version = focus.version
    val cta = FocusCtaPolicy.library(focus.ready, version.update)
    val view = if (cta.isUpdate) updateCtaView(cta, version) else libraryCtaView(
        cta,
        if (focus.forAndroid) tr("Open", "Abrir") else stageOpenLabel(scene.state.runners, scene.state.choosingRunner, ctx.embedded),
        extras,
        version,
    )
    val onUpdateAction = updateHandler(version)
    GameFocusMoment(
        scene = scene,
        ctx = ctx,
        model = FocusModel(
            source = LibrarySource,
            title = focus.gameName,
            fallbackRes = R.raw.fauux_cables,
            cta = cta,
            view = view,
            fill = FocusCtaPolicy.fill(cta, version.update?.progress),
            enabled = FocusCtaPolicy.acceptsTap(cta, otherFetchInFlight = version.held || focus.busy),
            onPrimary = {
                when (cta) {
                    FocusCta.PLAY -> PalcoActions.onOpenGame(focus)
                    FocusCta.UPDATE, FocusCta.UPDATE_FAILED -> version.update?.action?.let(onUpdateAction)
                    else -> Unit
                }
            },
            metaChips = extras.take(1) + scene.store?.tags.orEmpty(),
            stageCaption = if (cta.isUpdate) updateStageCaption(cta, version, view) else view.caption,
            resting = FocusSide.PLAY.takeIf { focus.ready },
            onUpdateAction = onUpdateAction,
            specs = librarySpecs(focus),
        ),
    )
}

/** What there is to say about the PC game before it is downloaded. */
internal fun pcCtaView(view: FocusCtaView, cta: FocusCta, focus: PalcoHubcapFocus, embedded: Boolean): FocusCtaView {
    val protection = focus.protection
    if (cta != FocusCta.DOWNLOAD) return view
    // The second screen can't show the question: the button says where it is.
    val button = if (focus.asking && !embedded) view.copy(label = ProtectionCopy.answerAbove(), icon = null, detail = null) else view
    return when {
        protection != null -> button.copy(caption = ProtectionCopy.line(protection), warns = true)
        // Next to an Android version, the PC game has to say what it is.
        focus.port != null -> button.copy(caption = PortCopy.pcSentence())
        else -> button
    }
}

private fun updateHandler(version: PalcoGameVersion): (UpdateAction) -> Unit = { action ->
    version.path?.let { PalcoActions.onUpdateGame(it, action) }
}

/** Poster for the trailer card: a screenshot that isn't the cover (so it differs from the hero). */
private fun trailerPosterOf(media: GameMedia?, gallery: List<String>): String? =
    media?.screenshots?.lastOrNull() ?: media?.backdropUrl ?: gallery.firstOrNull()?.takeIf { it.startsWith("http") }

@Composable
private fun GameFocusMoment(scene: CompanionScene, ctx: StageContext, model: FocusModel) {
    when {
        ctx.phone && ctx.wide -> PhoneLandscapeFocus(scene, ctx, model)
        ctx.phone -> PhonePortraitFocus(scene, ctx, model)
        else -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (ctx.wide && maxWidth >= 720.dp && maxWidth >= maxHeight * 1.6f) {
                AmplifiedFocus(scene, ctx, model)
            } else {
                FoldFocus(scene, ctx, model, foldHeight = maxHeight, stacked = !ctx.wide)
            }
        }
    }
}

/** `PC | Android` over the buttons, exactly as wide as they are. */
@Composable
private fun SwitchOverActions(switch: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Layout(contents = listOf(switch, actions)) { (top, bottom), constraints ->
        val gap = 10.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val buttons = bottom.map { it.measure(loose) }
        val width = buttons.maxOf { it.width }
        val over = top.map { it.measure(loose.copy(minWidth = width, maxWidth = width)) }
        val below = over.sumOf { it.height + gap }
        layout(width, below + buttons.maxOf { it.height }) {
            over.forEach { it.placeRelative(0, 0) }
            buttons.forEach { it.placeRelative(0, below) }
        }
    }
}

@Composable
private fun FocusActions(
    scene: CompanionScene,
    ctx: StageContext,
    model: FocusModel,
    height: Dp,
    fillWidth: Boolean,
    /** `PC | Android` beside the buttons instead of over them: a low window has no height to spare. */
    beside: Boolean = false,
) {
    val trailer = scene.media?.trailerUrl
    val focus = scene.state.libraryFocus
    val port = model.port
    val switch: @Composable (Modifier) -> Unit = { modifier ->
        if (port != null && !port.only) {
            PlatformSwitch(
                android = port.android,
                onChange = { PalcoActions.onPortSide(port.appId, it) },
                modifier = modifier.fillsIn(order = 2),
                height = if (beside) height else 44.dp,
                tight = beside,
                accent = ctx.colors.accent,
                onAccent = ctx.colors.onAccent,
            )
        }
    }
    val actions: @Composable () -> Unit = {
        FocusActionGroup(
            cta = model.cta,
            view = model.view,
            fill = model.fill,
            accent = ctx.colors.accent,
            onAccent = ctx.colors.onAccent,
            enabled = model.enabled,
            onPrimary = model.onPrimary,
            height = height,
            fillWidth = fillWidth,
            // The switch above it needs the room.
            aloneWidth = if (port != null) 224.dp else 180.dp,
            side = model.portSide ?: FocusCtaPolicy.side(model.cta, !trailer.isNullOrBlank(), model.resting),
            onSide = { side ->
                when (side) {
                    FocusSide.TRAILER -> trailer?.let(ctx.onPlayTrailer)
                    FocusSide.PLAY, FocusSide.RUNNERS -> focus?.let { PalcoActions.onOpenGame(it) }
                    FocusSide.LIBRARY -> PalcoActions.onOpenLibrary()
                    FocusSide.CANCEL_UPDATE -> model.onUpdateAction(UpdateAction.CANCEL)
                    FocusSide.VERSIONS -> port?.let { PalcoActions.onPort(it.appId, PortAction.VERSIONS) }
                    FocusSide.PAGE -> port?.let { PalcoActions.onPort(it.appId, PortAction.PAGE) }
                    FocusSide.UPDATE_APP -> port?.let { PalcoActions.onPort(it.appId, PortAction.UPDATE) }
                    FocusSide.CANCEL_APP -> port?.let { PalcoActions.onPort(it.appId, PortAction.CANCEL) }
                }
            },
        )
    }
    if (beside && port != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            switch(Modifier.width(186.dp))
            Box(Modifier.weight(1f)) { actions() }
        }
    } else {
        SwitchOverActions({ switch(Modifier) }, actions)
    }
}

@Composable
private fun FocusTitle(ctx: StageContext, model: FocusModel, size: Int, lines: Int, chipLines: Int = Int.MAX_VALUE) {
    FocusHeadline(
        title = model.title,
        status = model.view.status,
        metaChips = model.metaChips,
        accent = ctx.colors.accent,
        titleSize = size,
        titleLines = lines,
        chipLines = chipLines,
        inlineSource = model.source.takeIf { ctx.embedded && !ctx.detailBar },
    )
}

@Composable
private fun FocusReading(
    scene: CompanionScene,
    ctx: StageContext,
    model: FocusModel,
    aboutMaxLines: Int,
    trailerCard: Boolean,
    signature: Boolean,
    /** Community reports shown in place; the second screen keeps to the verdict. */
    reports: Int = 2,
) {
    if (!builtAfter(5)) return
    val community = scene.state.community
    val library = scene.state.libraryFocus
    FocusDetails(
        description = scene.media?.description,
        descriptionLoading = scene.mediaLoading,
        specs = model.specs,
        trailerUrl = scene.media?.trailerUrl.takeIf { trailerCard },
        trailerPoster = trailerPosterOf(scene.media, scene.gallery),
        onPlayTrailer = ctx.onPlayTrailer,
        colors = ctx.colors,
        aboutMaxLines = aboutMaxLines,
        signature = signature,
        reduced = rememberReducedMotion(),
        dlc = library?.takeIf { it.dlc.isNotEmpty() && it.ready }?.let { focus ->
            { m ->
                val free = !focus.busy && !focus.version.held && focus.version.update?.busy != true
                DlcRow(focus.dlc, enabled = free, onClick = { focus.path?.let(PalcoActions.onDlc) }, modifier = m)
            }
        },
        community = if (community == null) {
            null
        } else {
            { m ->
                CommunityCard(
                    focus = community,
                    actions = PalcoActions.community,
                    accent = ctx.colors.accent,
                    previews = if (ctx.embedded) reports else 0,
                    onOpen = ctx.onOpenCommunity,
                    modifier = m,
                )
            }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Second screen
// ---------------------------------------------------------------------------------------------

/**
 * The Companion's focus. First view = one fold exactly as tall as the display: title, status and
 * action, then the photos at whatever height is left, then the pills. [stacked] is the portrait
 * second screen (action under the status, full width).
 */
@Composable
private fun FoldFocus(scene: CompanionScene, ctx: StageContext, model: FocusModel, foldHeight: Dp, stacked: Boolean) {
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val scroll = rememberScrollState()
    val fontScale = LocalDensity.current.fontScale
    var foldPx by remember { mutableIntStateOf(0) }
    // The name's bar stays over the top: what comes first under the photos stops below it.
    val underBar = with(LocalDensity.current) { 44.dp.roundToPx() }
    // Large text grows the title/caption: keep the photo worth looking at and let the fold scroll.
    val fold = maxOf(foldHeight, 170.dp + (if (model.port != null) 54.dp else 0.dp) + (if (stacked) 220.dp else 150.dp) * fontScale)

    fun glideTo(px: Int) {
        scope.launch { if (reduced) scroll.scrollTo(px) else scroll.animateScrollTo(px, tween(620, easing = EmphasizedDecelerate)) }
    }

    // Past the title, the top bar takes it over (and offers the way back to the photos).
    val chrome = ctx.chrome
    if (chrome != null) {
        LaunchedEffect(chrome, model.title) {
            snapshotFlow { foldPx > 0 && scroll.value > foldPx * 0.28f }.collect { past ->
                chrome.onReturn = { glideTo(0) }
                chrome.collapsedTitle = if (past) model.title else null
            }
        }
        DisposableEffect(chrome, model.title) {
            onDispose { if (chrome.collapsedTitle == model.title) chrome.collapsedTitle = null }
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll)) {
        Column(modifier = Modifier.fillMaxWidth().height(fold).onSizeChanged { foldPx = it.height }) {
            // The same head as on the main display: the name, what the game is, then the buttons with all they say.
            Column(Modifier.fillsIn(order = 0)) {
                FocusTitle(ctx, model, size = if (model.title.length > 26) 28 else 34, lines = 2, chipLines = 1)
            }
            Spacer(Modifier.height(14.dp))
            FocusActions(scene, ctx, model, height = 56.dp, fillWidth = true, beside = !stacked)
            // What went wrong needs more room than what happens next.
            val explaining = model.cta == FocusCta.RETRY || model.cta == FocusCta.UPDATE_FAILED
            var explanation by remember { mutableStateOf(model.stageCaption) }
            if (model.stageCaption.isNotBlank()) explanation = model.stageCaption
            AnimatedVisibility(
                visible = model.stageCaption.isNotBlank(),
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
            ) {
                FocusCaption(
                    text = explanation,
                    error = model.cta == FocusCta.RETRY, warning = model.view.warns,
                    indent = 2.dp,
                    maxLines = if (explaining) 3 else 2,
                    modifier = Modifier.fillsIn(order = 3).padding(top = 10.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            StageGallery(
                scene = scene,
                ctx = ctx,
                model = model,
                modifier = Modifier.weight(1f),
                bleed = 28.dp.takeIf { !stacked } ?: 24.dp,
                onAbout = { glideTo(foldPx - underBar) },
            )
        }
        Spacer(Modifier.height(18.dp))
        FocusReading(scene, ctx, model, aboutMaxLines = 5, trailerCard = true, signature = true)
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Photos + footer (pills · community verdict · n / N · About ⌄) for the second screen and the
 * amplified detail. The verdict is only there on the second screen: the detail has its card in view.
 */
@Composable
private fun StageGallery(
    scene: CompanionScene,
    ctx: StageContext,
    model: FocusModel,
    modifier: Modifier,
    bleed: Dp,
    onAbout: (() -> Unit)?,
) {
    // Its room is kept: nothing moves when it comes.
    if (!builtAfter(3)) return Spacer(modifier.fillMaxWidth())
    val images = scene.gallery
    val count = images.size
    val state = rememberHeroGalleryState(count, scene.selectedIndex, ctx.onSelectMedia)
    Column(modifier = modifier.fillMaxWidth()) {
        HeroPhotos(
            state = state,
            images = images,
            title = model.title,
            fallbackRes = model.fallbackRes,
            placeholder = ctx.colors.target,
            onOpenImage = ctx.onOpenImage,
            bleed = bleed,
            fillHeight = true,
            peek = 40.dp,
            minAspect = 1.5f,
            alignEnds = true,
            modifier = Modifier.weight(1f).fillsIn(order = 3, from = FillFrom.END).stageShared(photoKey(scene.gameKey).takeIf { count > 0 }, StagePhotoShape),
        )
        if (count > 1 || onAbout != null) {
            Row(
                modifier = Modifier.fillsIn(order = 5).fillMaxWidth().padding(top = 8.dp).height(40.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PhotoPills(state, count, ctx.colors)
                BoxWithConstraints(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (!ctx.embedded) CommunityPill(scene.state.community, room = maxWidth, onClick = { ctx.onOpenCommunity(null) })
                }
                if (count > 1) PhotoCounter(state.focused, count, ctx.colors)
                if (onAbout != null) GlidePill(tr("About", "Sobre"), onClick = onAbout)
            }
        }
    }
}

/**
 * Amplified detail on the Thor's main screen (very wide): big photos on the left, an editorial
 * rail (About, at a glance, trailer card) on the right.
 */
@Composable
private fun AmplifiedFocus(scene: CompanionScene, ctx: StageContext, model: FocusModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) { FocusTitle(ctx, model, size = 34, lines = 2) }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = 400.dp)) {
                FocusActions(scene, ctx, model, height = 56.dp, fillWidth = false)
                if (model.view.caption.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    FocusCaption(text = model.view.caption, error = model.cta == FocusCta.RETRY, warning = model.view.warns, indent = 2.dp, align = TextAlign.End, maxLines = if (model.port != null) 4 else 3, modifier = Modifier.fillsIn(order = 3))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            StageGallery(
                scene = scene,
                ctx = ctx,
                model = model,
                modifier = Modifier.weight(1.75f).fillMaxHeight(),
                bleed = 0.dp,
                onAbout = null,
            )
            Column(modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                FocusReading(scene, ctx, model, aboutMaxLines = 6, trailerCard = true, signature = false)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Phone
// ---------------------------------------------------------------------------------------------

@Composable
private fun PhoneActions(scene: CompanionScene, ctx: StageContext, model: FocusModel, height: Dp) {
    Column(modifier = Modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
        FocusActions(scene, ctx, model, height = height, fillWidth = true)
        if (model.view.caption.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            FocusCaption(text = model.view.caption, error = model.cta == FocusCta.RETRY, warning = model.view.warns, maxLines = if (model.cta == FocusCta.UPDATE_FAILED || model.port != null) 5 else if (model.view.warns) 3 else 2, modifier = Modifier.fillsIn(order = 3))
        }
    }
}

/** Landscape: info + actions + About/specs on the left (scrolls), photos on the right. */
@Composable
private fun PhoneLandscapeFocus(scene: CompanionScene, ctx: StageContext, model: FocusModel) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(modifier = Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            FocusTitle(ctx, model, size = 28, lines = 3)
            Spacer(Modifier.height(18.dp))
            PhoneActions(scene, ctx, model, height = 56.dp)
            Spacer(Modifier.height(20.dp))
            // The button group normally carries the trailer here; an update takes that spot, so the
            // card stands in for it.
            FocusReading(scene, ctx, model, aboutMaxLines = 3, trailerCard = model.cta.isUpdate, signature = false)
            Spacer(Modifier.height(24.dp))
        }
        Column(modifier = Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            key(model.title) {
                PhoneGallery(
                    images = scene.gallery,
                    fallbackRes = model.fallbackRes,
                    title = model.title,
                    selectedIndex = scene.selectedIndex,
                    ctx = ctx,
                    bleed = 0.dp,
                    fillHeight = true,
                )
            }
        }
    }
}

/** Portrait: one continuous, scrollable editorial column — no dead space under the photos. */
@Composable
private fun PhonePortraitFocus(scene: CompanionScene, ctx: StageContext, model: FocusModel) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        FocusTitle(ctx, model, size = 34, lines = 3)
        Spacer(Modifier.height(22.dp))
        PhoneActions(scene, ctx, model, height = 64.dp)
        Spacer(Modifier.height(26.dp))
        key(model.title) {
            PhoneGallery(
                images = scene.gallery,
                fallbackRes = model.fallbackRes,
                title = model.title,
                selectedIndex = scene.selectedIndex,
                ctx = ctx,
                // Matches CompanionScreen's horizontal padding: the carousel runs edge to edge.
                bleed = 24.dp,
                fillHeight = false,
            )
        }
        Spacer(Modifier.height(28.dp))
        FocusReading(scene, ctx, model, aboutMaxLines = 4, trailerCard = true, signature = true, reports = 3)
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Reading part: About, at a glance, trailer, sign-off
// ---------------------------------------------------------------------------------------------

/** One "at a glance" tile. */
internal data class FocusSpec(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val emphasized: Boolean = false,
)

/** About + community + at-a-glance tiles + trailer card + sign-off, each easing in as it arrives. */
@Composable
private fun FocusDetails(
    description: String?,
    descriptionLoading: Boolean,
    specs: List<FocusSpec>,
    trailerUrl: String?,
    trailerPoster: String?,
    onPlayTrailer: (String) -> Unit,
    colors: StageColors,
    aboutMaxLines: Int,
    signature: Boolean,
    reduced: Boolean,
    /** What DLC an installed game has. */
    dlc: (@Composable (Modifier) -> Unit)?,
    community: (@Composable (Modifier) -> Unit)?,
) {
    val motion = MaterialTheme.motionScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        dlc?.invoke(Modifier.focusReveal(order = 0, reduced = reduced))
        // About / trailer come from Steam after the cover: they expand in (and out on failure)
        // instead of popping, so the column below never jumps.
        AnimatedVisibility(
            visible = !description.isNullOrBlank() || descriptionLoading,
            enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
        ) {
            AboutCard(
                description = description,
                loading = descriptionLoading,
                accent = colors.accent,
                maxLines = aboutMaxLines,
                reduced = reduced,
                modifier = Modifier.focusReveal(order = 0, reduced = reduced),
            )
        }
        community?.invoke(Modifier.focusReveal(order = 1, reduced = reduced))
        if (specs.isNotEmpty()) {
            SpecTiles(
                specs = specs,
                accent = colors.accent,
                modifier = Modifier.focusReveal(order = 2, reduced = reduced),
            )
        }
        AnimatedVisibility(
            visible = !trailerUrl.isNullOrBlank(),
            enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
        ) {
            // Keep the last URL while the card animates out.
            val url = remember { mutableStateOf(trailerUrl) }
            if (!trailerUrl.isNullOrBlank()) url.value = trailerUrl
            TrailerCard(
                poster = trailerPoster,
                accent = colors.accent,
                onAccent = colors.onAccent,
                reduced = reduced,
                onClick = { url.value?.let(onPlayTrailer) },
                modifier = Modifier.focusReveal(order = 3, reduced = reduced),
            )
        }
        if (signature) WiredSignature(Modifier.padding(top = 10.dp))
    }
}

/**
 * Sections rise and fade in (staggered) when they enter the composition. Plays once per entry —
 * browsing games on the Thor updates the content in place instead of re-blinking every section.
 */
@Composable
internal fun Modifier.focusReveal(order: Int, reduced: Boolean): Modifier {
    // On a page that puts itself together they wait for what comes above them.
    val entrance = LocalPageEntrance.current
    val fills = remember { entrance != null }
    if (fills) return fillsIn(order + 4)
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            delay(60L * order)
            progress.animateTo(1f, tween(durationMillis = 520, easing = EmphasizedDecelerate))
        }
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}

/** Editorial "About" card: accent rule, Steam's short description, read-more; skeleton while loading. */
@Composable
private fun AboutCard(
    description: String?,
    loading: Boolean,
    accent: Color,
    maxLines: Int,
    reduced: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    var expanded by remember(description) { mutableStateOf(false) }
    var overflowing by remember(description) { mutableStateOf(false) }
    val canToggle = !description.isNullOrBlank() && (overflowing || expanded)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = c.surfaceContainerLow.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (canToggle) Modifier.expressiveClickable { expanded = !expanded } else Modifier)
                .padding(20.dp)
                .drawBehind {
                    // Vertical accent rule fading down — the editorial spine of the card.
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0f))),
                        size = Size(3.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                }
                .padding(start = 18.dp),
        ) {
            Text(
                text = tr("About", "Sobre"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent.readable(),
            )
            Spacer(Modifier.height(10.dp))
            Crossfade(
                targetState = description?.takeIf { it.isNotBlank() },
                animationSpec = motion.defaultEffectsSpec(),
                label = "about-text",
                modifier = Modifier.animateContentSize(motion.defaultSpatialSpec()),
            ) { text ->
                if (text == null) {
                    if (loading) SkeletonLines(lines = 3, reduced = reduced)
                    return@Crossfade
                }
                Column {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                        color = c.onSurface.copy(alpha = 0.9f),
                        maxLines = if (expanded) Int.MAX_VALUE else maxLines,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) overflowing = it.hasVisualOverflow },
                        modifier = Modifier.animateContentSize(motion.defaultSpatialSpec()),
                    )
                    if (canToggle) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (expanded) tr("Show less", "Mostrar menos") else tr("Read more", "Ler mais"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = accent.readable(),
                            )
                            Icon(
                                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = accent.readable(),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Soft pulsing placeholder lines while Steam's description loads. */
@Composable
internal fun SkeletonLines(lines: Int, reduced: Boolean) {
    val c = MaterialTheme.colorScheme
    val pulse = if (reduced || !surfaceVisible()) {
        remember { mutableStateOf(0.10f) }
    } else {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = 0.06f,
            targetValue = 0.16f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "skeleton-alpha",
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(lines) { i ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (i == lines - 1) 0.6f else 1f)
                    .height(12.dp)
                    .clip(PillShape)
                    .drawBehind { drawRect(c.onSurface.copy(alpha = pulse.value)) },
            )
        }
    }
}

/**
 * "At a glance": an M3 Expressive *connected* tile group — outer corners fully rounded, inner
 * corners tight, 4 dp gaps — so the specs read as one object rather than generic cards. More than
 * three facts wrap into rows of the same object.
 */
@Composable
internal fun SpecTiles(specs: List<FocusSpec>, accent: Color, modifier: Modifier = Modifier) {
    val rows = specs.chunked(specColumns(specs.size))
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { r, row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.forEachIndexed { i, spec ->
                    fun corner(top: Boolean, start: Boolean): Dp {
                        val outer = r == (if (top) 0 else rows.lastIndex) && i == (if (start) 0 else row.lastIndex)
                        return if (outer) 24.dp else 8.dp
                    }
                    SpecTile(
                        spec = spec,
                        accent = accent,
                        shape = RoundedCornerShape(
                            topStart = corner(top = true, start = true),
                            topEnd = corner(top = true, start = false),
                            bottomStart = corner(top = false, start = true),
                            bottomEnd = corner(top = false, start = false),
                        ),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpecTile(spec: FocusSpec, accent: Color, shape: Shape, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (spec.emphasized) accent.copy(alpha = 0.16f) else c.surfaceContainerHigh.copy(alpha = 0.52f),
        border = BorderStroke(1.dp, if (spec.emphasized) accent.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.06f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp).semantics(mergeDescendants = true) {}) {
            Icon(
                spec.icon,
                contentDescription = null,
                tint = if (spec.emphasized) accent.readable() else c.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(12.dp))
            // Builds and sizes arrive after the first frame: the value swaps, the tile stays put.
            Crossfade(targetState = spec.value, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "spec-value") { value ->
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelMedium,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Cinematic trailer card: a screenshot poster, accent wash and an M3E cookie-shaped play button. */
@Composable
private fun TrailerCard(
    poster: String?,
    accent: Color,
    onAccent: Color,
    reduced: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    // One expressive settle-in turn when the card appears (no endless animation: the Thor and
    // phones are handhelds, an infinite transition would keep the frame clock running).
    val spin = remember { Animatable(if (reduced) 0f else -120f) }
    LaunchedEffect(Unit) {
        if (!reduced) spin.animateTo(0f, tween(durationMillis = 1100, easing = EmphasizedDecelerate))
    }
    Surface(
        modifier = modifier.fillMaxWidth().aspectRatio(2.1f).expressiveClickable(shape = RoundedCornerShape(28.dp), onClick = onClick),
        shape = RoundedCornerShape(28.dp),
        color = accent.copy(alpha = 0.12f).compositeOver(c.surfaceContainerLow),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!poster.isNullOrBlank()) {
                AsyncImage(
                    model = remember(poster, context) {
                        ImageRequest.Builder(context).data(poster).crossfade(260).build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier.fillMaxSize().drawBehind {
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Black.copy(alpha = 0.86f), Color.Black.copy(alpha = 0.40f), Color.Transparent),
                        ),
                    )
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.26f))))
                },
            )
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { rotationZ = spin.value }
                            .clip(cookie)
                            .background(accent),
                    )
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = onAccent,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = tr("Watch the trailer", "Assistir ao trailer"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = tr("Plays right here", "Toca aqui mesmo"),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

/** Quiet Lain sign-off at the end of the focus column. */
@Composable
internal fun WiredSignature(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            StageLain(gifRes = R.raw.fauux_wired_eye, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "PRESENT DAY · PRESENT TIME",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp),
            color = c.onSurfaceVariant.copy(alpha = 0.55f),
        )
    }
}
