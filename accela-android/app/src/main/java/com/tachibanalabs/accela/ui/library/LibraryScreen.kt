@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.library

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.components.AccelaProgressBar
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.coverRatio
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaChip
import com.tachibanalabs.accela.ui.components.AccelaDialog
import com.tachibanalabs.accela.ui.components.AccelaSearchField
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.AccelaSnackbarHost
import com.tachibanalabs.accela.ui.components.CardLook
import com.tachibanalabs.accela.ui.components.ContainerTransform
import com.tachibanalabs.accela.ui.components.EmptyState
import com.tachibanalabs.accela.ui.components.HideDock
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.dockContentPadding
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.LockTabSwipe
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.OriginCard
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.StatusBadge
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.collapseUp
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.components.rememberOriginCard
import com.tachibanalabs.accela.ui.components.rememberOriginTracker
import com.tachibanalabs.accela.ui.components.tonalPlaceholder
import com.tachibanalabs.accela.ui.community.CommunityCard
import com.tachibanalabs.accela.ui.community.CommunitySheet
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.runner.openLabel
import com.tachibanalabs.accela.ui.stage.PalcoBridge
import com.tachibanalabs.accela.ui.stage.PalcoController
import com.tachibanalabs.accela.ui.stage.formatBytes
import com.tachibanalabs.accela.ui.stage.formatCount
import com.tachibanalabs.accela.ui.stage.monogramFor
import com.tachibanalabs.accela.ui.state.AccelaRuntime
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.UpdatesUiState
import com.tachibanalabs.accela.ui.state.communityOf
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.monoValue
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * **Library** — the games found in the configured destination folder (2026-12-17 M3E rework).
 *
 * One continuous composition (phone + Thor):
 *  - Header: headline + live summary (games · size · folder) and a tonal refresh / Companion action.
 *  - Spotlight: the most recently installed game as a cinematic cover with a cookie play button;
 *    it recedes (collapses up) as soon as the user starts *finding* — typing, a query, a filter.
 *  - Search field + filter chips with live counts + connected sort group, one scrollable row.
 *  - Cover grid of tactile cards (press scale + corner morph, haptics, quick play, ⋮ M3E menu,
 *    long-press for actions). Scanning shows skeletons shaped like the grid.
 *  - Tap a cover → the card grows into a full editorial game page (container transform): cover,
 *    badges, play, action group, quick-facts tiles, path, delete. Back shrinks it home.
 *
 * Behaviour preserved from 1.4.0: real scan of the destination (`AndroidLibraryDataSource`),
 * compatibility detection (applied automatically on download, by hand only for games missing it), opening in any
 * installed runner (`RunnerCoordinator`), open folder, copy/share path, delete with confirmation,
 * Companion focus (`PalcoBridge`) — with
 * the Companion on, tapping only focuses the game there and details stay in the ⋮ menu.
 */
@Composable
fun LibraryRoute(
    modifier: Modifier = Modifier,
    controller: LibraryController? = null,
    dataSource: LibraryDataSource? = null,
    destinationRoot: String = StoragePaths.defaultDestination(),
    onPickZip: (() -> Unit)? = null,
    onSearchHubcap: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onOpenStatus: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    /** Opens the destination folder, when the card it is on is gone. */
    onChooseFolder: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    palcoActive: Boolean = false,
    @Suppress("UNUSED_PARAMETER") statusTone: StatusTone = StatusTone.ROSE,
    contentInsets: Boolean = false,
    /** Called with the folder of a game that was deleted, so the rest of the app lets go of it. */
    onGameDeleted: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val palco: PalcoController? = com.tachibanalabs.accela.ui.stage.LocalPalcoController.current
    val ownsController = controller == null
    // Keyed on destinationRoot: the first composition may use the dynamic default before the
    // DataStore delivers the saved destination; without the key the Library scanned the wrong folder.
    val ctrl = controller ?: remember(destinationRoot, dataSource) {
        LibraryController(
            source = dataSource ?: AndroidLibraryDataSource(context),
            destinationRoot = destinationRoot,
        )
    }
    val scanned by ctrl.state.collectAsStateWithLifecycle()
    val state = remember(scanned) { scanned.withDownload() }
    // Versions/updates live in the process-wide controller (same instance the app shell uses).
    val inspection = LocalInspectionMode.current
    val app = remember(context, inspection) {
        if (inspection) null else (context.applicationContext as? Application)?.let(AccelaRuntime::shared)
    }
    val updates by remember(app) {
        app?.state?.map(LibraryUpdates::from)?.distinctUntilChanged() ?: flowOf(LibraryUpdates())
    }.collectAsStateWithLifecycle(remember(app) { app?.state?.value?.let(LibraryUpdates::from) ?: LibraryUpdates() })
    // The download that is filling a folder. Followed from any tab, so its card is right on arrival.
    val download by remember(app) {
        app?.state?.map(LibraryDownload::from)?.distinctUntilChanged() ?: flowOf(null)
    }.collectAsStateWithLifecycle(remember(app) { app?.state?.value?.let(LibraryDownload::from) })
    LaunchedEffect(ctrl, download) { ctrl.setDownload(download) }
    val runnerNames by remember(app) {
        app?.state?.map { it.runners.names }?.distinctUntilChanged() ?: flowOf(null)
    }.collectAsStateWithLifecycle(remember(app) { app?.state?.value?.runners?.names })
    val focusedGame by PalcoBridge.libraryFocus.collectAsStateWithLifecycle()
    val companionOn = palcoActive || (palco?.snapshot?.value?.palcoVisible == true)
    val internalSnackbar = remember { SnackbarHostState() }
    val snackbar = snackbarHostState ?: internalSnackbar
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val tabActive = LocalTabActive.current
    val origin = rememberOriginTracker()
    val gridState = rememberLazyGridState()

    var detailsGame by remember { mutableStateOf<LibraryGameUi?>(null) }
    var deleteTarget by remember { mutableStateOf<LibraryGameUi?>(null) }
    var fixTarget by remember { mutableStateOf<Pair<LibraryGameUi, CompatibilityFix>?>(null) }
    var menuGameId by remember { mutableStateOf<String?>(null) }
    var fieldFocused by remember { mutableStateOf(false) }
    var detailCovers by remember { mutableStateOf(false) }
    var showUpdates by remember { mutableStateOf(false) }
    var verifyingPath by remember { mutableStateOf<String?>(null) }

    // One early scan while the tab is still out of sight, so the first visit finds the games in place.
    LaunchedEffect(ctrl, tabActive) {
        if (!tabActive) delay(FIRST_SCAN_DELAY_MS)
        ctrl.load()
    }
    DisposableEffect(ctrl) {
        onDispose {
            // Leaving the Library always clears the Companion focus so the second screen never
            // keeps showing a game from a screen the user already left.
            ctrl.clearFocus()
            PalcoBridge.clearGameFocus()
            if (ownsController) ctrl.release()
        }
    }
    // The pager keeps this tab composed: leaving it behaves like leaving the screen used to
    // (Companion focus cleared, keyboard closed) and coming back rescans if the scan is stale —
    // so a game finished on Home shows up without a manual refresh.
    LaunchedEffect(tabActive) {
        if (tabActive) {
            // After the page has settled: what changed appears in place, nothing moves meanwhile.
            delay(RETURN_SCAN_DELAY_MS)
            val now = ctrl.state.value
            if (LibraryLayout.shouldRescanOnReturn(System.currentTimeMillis(), now.lastScanAtMillis, now.loading)) ctrl.refresh(quiet = true)
        } else {
            focusManager.clearFocus()
            ctrl.clearFocus()
        }
    }
    // Installed builds against Steam: quiet, cached for a day, no Hubcap quota.
    val installedKeys = remember(updates.ui.rows) { updates.ui.rows.map { it.game.path to it.game.appId } }
    LaunchedEffect(app, tabActive, installedKeys, updates.canCheck) { if (tabActive) app?.updates?.checkIfStale() }
    // A download or update that ends while the Library is open shows its new build right away.
    var seenFinished by remember { mutableStateOf(updates.finishedJobId) }
    LaunchedEffect(updates.finishedJobId, tabActive) {
        val id = updates.finishedJobId
        if (tabActive && id != seenFinished) {
            seenFinished = id
            if (id != null) ctrl.refresh(quiet = true)
        }
    }
    // The games come and go with their card.
    val cardGone by remember(app) {
        app?.state?.map { it.destination.missing }?.distinctUntilChanged() ?: flowOf(false)
    }.collectAsStateWithLifecycle(remember(app) { app?.state?.value?.destination?.missing ?: false })
    LaunchedEffect(cardGone, tabActive) {
        if (tabActive && !state.loading && cardGone != state.cardMissing) ctrl.refresh(quiet = true)
    }
    LaunchedEffect(ctrl) {
        ctrl.events.collectLatest { event ->
            when (event) {
                is LibraryEvent.Message -> scope.launch { snackbar.showSnackbar(event.text) }
                is LibraryEvent.Deleted -> onGameDeleted?.invoke(event.path)
            }
        }
    }
    // Keep the Companion focus fresh while the details page is open (e.g. after Goldberg toggle).
    LaunchedEffect(detailsGame, state.games) {
        val g = detailsGame
        if (g != null) {
            val fresh = state.games.firstOrNull { it.id == g.id }
            if (fresh != null && fresh != g) {
                detailsGame = fresh
                ctrl.focus(fresh)
            } else if (fresh == null && g.download != null) {
                // The download was cancelled or failed and its folder is gone: so is its page.
                detailsGame = null
                ctrl.clearFocus()
            }
        }
    }

    val forceDetails: (LibraryGameUi, OriginCard) -> Unit = { game, card ->
        ctrl.focus(game)
        origin.capture(card)
        detailsGame = game
    }
    val openDetails: (LibraryGameUi, OriginCard) -> Unit = { game, card ->
        focusManager.clearFocus()
        // Split of duties: with the Companion visible, the grid just selects; the second screen
        // owns the focused game + primary action. Details still reachable from the ⋮ menu.
        // Only a card that really opens is captured: it is released when its page closes.
        if (companionOn) ctrl.focus(game) else forceDetails(game, card)
    }
    // The shell draws the sheet this may lead to (which runner, or how to add the game to it).
    val play: (LibraryGameUi) -> Unit = { game -> app?.runners?.open(game.name, game.path, game.appId) }
    val chooseRunner: (LibraryGameUi) -> Unit = { game -> app?.runners?.choose(game.name, game.path, game.appId) }
    val copyPath: (LibraryGameUi) -> Unit = { game ->
        copyText(context, game.path, label = tr("ACCELA — path", "ACCELA — caminho"))
        scope.launch { snackbar.showSnackbar(tr("Path copied: ${game.path}", "Caminho copiado: ${game.path}")) }
    }
    val openFolder: (LibraryGameUi) -> Unit = { game ->
        if (!ctrl.openFolder(game)) {
            scope.launch { snackbar.showSnackbar(tr("Could not open the folder for ${game.name}.", "Não foi possível abrir a pasta de ${game.name}.")) }
        }
    }
    val share: (LibraryGameUi) -> Unit = { game ->
        if (!ctrl.shareGame(game)) {
            scope.launch { snackbar.showSnackbar(tr("Sharing is unavailable on this device.", "Compartilhamento indisponível neste aparelho.")) }
        }
    }
    // An update rewrites the folder: nothing else may touch it until it ends.
    val whenUnlocked: (LibraryGameUi, () -> Unit) -> Unit = { game, block ->
        if (game.download?.isUpdate == false) {
            scope.launch { snackbar.showSnackbar(tr("${game.name} is still downloading. To stop it, cancel the download on Home.", "${game.name} ainda está baixando. Para parar, cancele o download no Início.")) }
        } else if (updates.locked(game.path)) {
            scope.launch { snackbar.showSnackbar(tr("${game.name} is updating. Try again when it finishes.", "${game.name} está atualizando. Tente quando terminar.")) }
        } else {
            block()
        }
    }
    val requestDelete: (LibraryGameUi) -> Unit = { game -> whenUnlocked(game) { deleteTarget = game } }
    val fixFor: (LibraryGameUi) -> CompatibilityFix? = { game ->
        CompatibilityFix.offered(game, working = state.busyGameId != null, locked = updates.locked(game.path), jobRunning = updates.jobRunning)
    }
    val onUpdateAction: (String, UpdateAction) -> Unit = { path, action ->
        when (action) {
            UpdateAction.UPDATE, UpdateAction.RETRY -> if (ctrl.state.value.busyGameId == path) {
                scope.launch { snackbar.showSnackbar(tr("This game is still being changed. Try again in a moment.", "Este jogo ainda está sendo alterado. Tente daqui a pouco.")) }
            } else {
                app?.updates?.update(path)
            }
            UpdateAction.CANCEL -> app?.updates?.cancelPreparation()
            UpdateAction.VERIFY -> {
                app?.updates?.awaitVerification(path)
                verifyingPath = path
            }
            UpdateAction.OPEN_SETTINGS -> {
                app?.updates?.dismissFailure(path)
                showUpdates = false
                detailsGame = null
                onOpenSettings?.invoke()
            }
        }
    }

    // ---- Intent / back / shell contract ----
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        // Keyboard closed by the system: the field lets go so the spotlight can come back.
        if (imeWasVisible && !imeVisible && fieldFocused) focusManager.clearFocus()
        imeWasVisible = imeVisible
    }
    LockTabSwipe(detailsGame != null || fieldFocused)
    HideDock(detailsGame != null)
    BackHandler(enabled = tabActive && detailsGame != null) { detailsGame = null }
    BackHandler(enabled = tabActive && detailsGame == null && (fieldFocused || state.query.isNotEmpty() || state.filter != LibraryFilter.ALL)) {
        if (fieldFocused) {
            focusManager.clearFocus()
        } else {
            ctrl.setQuery("")
            ctrl.setFilter(LibraryFilter.ALL)
        }
    }
    OnTabReselect("library") {
        when {
            detailsGame != null -> detailsGame = null
            fieldFocused -> focusManager.clearFocus()
            else -> gridState.animateScrollToItem(0)
        }
    }

    val finding = LibraryLayout.finding(fieldFocused, state.query, state.filter)
    val reduced = rememberReducedMotion()
    val findProgress by animateFloatAsState(
        targetValue = if (finding) 1f else 0f,
        animationSpec = if (reduced) snap() else AccelaMotion.settle,
        label = "library-find",
    )
    val body = LibraryLayout.body(state)
    val spotlight = remember(state.games) { LibraryLayout.spotlight(state.games) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (contentInsets) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier.accelaTopInset())
            .then(origin.hostModifier()),
    ) {
        // Under a settled game page the grid isn't drawn.
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = if (detailCovers) 0f else 1f }) {
            val wide = maxWidth > maxHeight
            val hPad = if (wide) 24.dp else 16.dp
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = if (wide) 200.dp else 150.dp),
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = dockContentPadding(PaddingValues(start = hPad, end = hPad, top = 8.dp, bottom = 16.dp)),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Already there during the first scan: the grid holds on to its first item, and would
                // open scrolled past everything that shows up above it.
                if (body == LibraryBody.GRID || body == LibraryBody.NO_MATCHES || body == LibraryBody.SCANNING) {
                    item(key = "tools", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryTools(
                            refreshing = state.refreshing || state.loading,
                            onRefresh = { ctrl.refresh() },
                            updates = updates.ui.takeIf { app != null && it.rows.isNotEmpty() },
                            onOpenUpdates = {
                                focusManager.clearFocus()
                                showUpdates = true
                                // First visit: the answer the user asked for is the check itself.
                                if (updates.ui.lastCheckedAtMs == null) app?.updates?.checkAll()
                            },
                        )
                    }
                }
                val sp = spotlight
                if (sp != null && (body == LibraryBody.GRID || body == LibraryBody.NO_MATCHES)) {
                    item(key = "spotlight", span = { GridItemSpan(maxLineSpan) }) {
                        val card = rememberOriginCard(origin, CardLook(corner = SpotlightCorner))
                        Box(Modifier.collapseUp { findProgress }) {
                            LibrarySpotlight(
                                game = sp,
                                wide = wide,
                                busy = state.workOn(sp) != null,
                                showPlay = !companionOn,
                                onOpen = { openDetails(sp, card) },
                                onPlay = { play(sp) },
                                coverModifier = card.modifier,
                            )
                        }
                    }
                }
                if (body != LibraryBody.EMPTY && body != LibraryBody.PERMISSION && body != LibraryBody.CARD_MISSING) {
                    item(key = "find", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryFindBar(
                            state = state,
                            fieldFocused = fieldFocused,
                            onFocusChange = { fieldFocused = it },
                            onQuery = ctrl::setQuery,
                            onFilter = ctrl::setFilter,
                            onSort = ctrl::setSort,
                            onExit = {
                                focusManager.clearFocus()
                                ctrl.setQuery("")
                            },
                        )
                    }
                }
                when (body) {
                    LibraryBody.SCANNING -> {
                        item(key = "scan-caption", span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.animateItem().padding(vertical = 4.dp),
                            ) {
                                LoadingIndicator(modifier = Modifier.size(28.dp), color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr("Looking for games in ${StoragePaths.displayPath(state.root)}…", "Procurando jogos em ${StoragePaths.displayPath(state.root)}…"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(List(6) { it }, key = { "skeleton-$it" }) { LibraryCardSkeleton(Modifier.animateItem()) }
                    }
                    LibraryBody.CARD_MISSING -> item(key = "card", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyState(
                            gifRes = R.raw.downloading_lain10,
                            title = StorageCopy.title(DestinationIssue.VOLUME_MISSING),
                            body = tr(
                                "Your games are on a card that isn't in the device. Put it back to see them.",
                                "Seus jogos estão em um cartão que não está no aparelho. Coloque-o de volta para vê-los.",
                            ),
                            gifHeight = 130.dp,
                            modifier = Modifier.animateItem(),
                            action = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AccelaButton(text = tr("Try again", "Tentar de novo"), onClick = { ctrl.refresh() }, icon = Icons.Rounded.Refresh, height = 48.dp)
                                    if (onChooseFolder != null) {
                                        AccelaButton(text = tr("Other folder", "Outra pasta"), onClick = onChooseFolder, icon = Icons.Rounded.FolderOpen, style = AccelaButtonStyle.TONAL, height = 48.dp)
                                    }
                                }
                            },
                        )
                    }
                    LibraryBody.PERMISSION -> item(key = "permission", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryPermissionState(
                            root = state.root,
                            onGrant = { ctrl.openAppSettings() },
                            onRetry = { ctrl.refresh() },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    LibraryBody.ERROR -> item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyState(
                            gifRes = R.raw.downloading_lain10,
                            title = tr("We couldn't read the library", "Não conseguimos ler a biblioteca"),
                            body = state.error ?: tr("Failed to read the library.", "Falha ao ler a biblioteca."),
                            gifHeight = 130.dp,
                            modifier = Modifier.animateItem(),
                            action = { AccelaButton(text = tr("Try again", "Tentar de novo"), onClick = { ctrl.refresh() }, icon = Icons.Rounded.Refresh) },
                        )
                    }
                    LibraryBody.EMPTY -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryEmptyState(onPickZip = onPickZip, onSearchHubcap = onSearchHubcap, onRescan = { ctrl.refresh() }, modifier = Modifier.animateItem())
                    }
                    LibraryBody.NO_MATCHES -> item(key = "nomatch", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryNoResultsState(
                            query = state.query,
                            onClear = {
                                ctrl.setQuery("")
                                ctrl.setFilter(LibraryFilter.ALL)
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    LibraryBody.GRID -> {
                        items(state.visibleGames, key = { it.id }, contentType = { "game" }) { game ->
                            val look = libraryCardLook(focused = focusedGame?.gameName == game.name)
                            val card = rememberOriginCard(origin, look)
                            LibraryCoverCard(
                                game = game,
                                version = updates.view(game.path),
                                work = state.workOn(game),
                                // While it travels, the outline belongs to the panel it is turning into.
                                look = if (card.travelling && !reduced) look.copy(border = null) else look,
                                showQuickOpen = !companionOn,
                                menuOpen = menuGameId == game.id,
                                onOpen = { openDetails(game, card) },
                                onMenuOpen = { menuGameId = game.id },
                                onMenuDismiss = { menuGameId = null },
                                onPlay = { play(game) },
                                modifier = Modifier
                                    .animateItem()
                                    .then(card.modifier),
                                menu = {
                                    GameMenuItems(
                                        openLabel = openLabel(runnerNames).takeIf { game.settled },
                                        onDetails = {
                                            menuGameId = null
                                            forceDetails(game, card)
                                        },
                                        fix = fixFor(game),
                                        onFix = { menuGameId = null; fixTarget = game to it },
                                        onPlay = { menuGameId = null; play(game) },
                                        onOpenFolder = { menuGameId = null; openFolder(game) },
                                        onCopyPath = { menuGameId = null; copyPath(game) },
                                        onShare = { menuGameId = null; share(game) },
                                        onDelete = { menuGameId = null; requestDelete(game) }.takeIf { game.download == null },
                                    )
                                },
                            )
                        }
                        item(key = "hint", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = if (companionOn) {
                                    tr("Tap a game to focus it on the Companion · hold for actions", "Toque em um jogo para focar no Companion · segure para ações")
                                } else {
                                    tr("Tap a game for details · hold for actions", "Toque em um jogo para ver detalhes · segure para ações")
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalAccelaColors.current.dimText,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        if (snackbarHostState == null) {
            AccelaSnackbarHost(
                hostState = internalSnackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            )
        }

        // ---- Details: the tapped card itself becomes the game page and goes back to being the card ----
        val detail = detailsGame?.let { g -> state.games.firstOrNull { it.id == g.id } ?: g }
        ContainerTransform(
            target = detail,
            originBounds = origin.origin,
            containerColor = MaterialTheme.colorScheme.background,
            originCorner = CardCorner,
            card = origin,
            onCovered = {
                detailCovers = it
                if (!it) origin.refresh()
            },
            onReleased = { origin.release() },
        ) { game ->
            LibraryGameDetail(
                game = game,
                version = updates.view(game.path),
                updateEnabled = updates.ui.preparing == null && state.busyGameId != game.id,
                onUpdateAction = { onUpdateAction(game.path, it) },
                work = state.workOn(game),
                fix = fixFor(game),
                onFix = { fixTarget = game to it },
                onBack = { detailsGame = null },
                runners = runnerNames,
                onPlay = { play(game) },
                onChooseRunner = { chooseRunner(game) },
                onOpenFolder = { openFolder(game) },
                onCopyPath = { copyPath(game) },
                onShare = { share(game) },
                onDelete = { requestDelete(game) },
                community = { app?.let { LibraryCommunity(it, game) } },
            )
        }

        // ---- Updates: every game, installed → latest ----
        if (showUpdates) {
            LibraryUpdatesSheet(
                ui = updates.ui,
                viewOf = { row -> updates.view(row.game.path) },
                onCheckAll = { app?.updates?.checkAll() },
                onAction = { row, action -> onUpdateAction(row.game.path, action) },
                onDismiss = { showUpdates = false },
            )
        }
        verifyingPath?.let {
            UpdateVerificationDialog(
                onClose = {
                    app?.updates?.awaitVerification(null)
                    verifyingPath = null
                },
                onVerified = {
                    app?.onCloudflareVerified()
                    verifyingPath = null
                },
                onPickZip = {
                    app?.updates?.awaitVerification(null)
                    verifyingPath = null
                    showUpdates = false
                    onPickZip?.invoke()
                },
            )
        }

        // ---- Compatibility by hand: what changes, and that it can be undone ----
        fixTarget?.let { (game, fix) ->
            AccelaDialog(
                title = fix.question,
                body = fix.explanation(game.name),
                confirmLabel = fix.confirm,
                icon = if (fix == CompatibilityFix.APPLY) Icons.Rounded.AutoAwesome else Icons.Rounded.Undo,
                onConfirm = {
                    fixTarget = null
                    // A download may have started, or the state changed, while the question was open.
                    val now = state.games.firstOrNull { it.id == game.id }
                    if (now != null && fixFor(now) == fix) {
                        ctrl.changeFix(now, fix)
                    } else {
                        scope.launch { snackbar.showSnackbar(tr("${game.name} can't be changed right now.", "Não dá para alterar ${game.name} agora.")) }
                    }
                },
                onDismiss = { fixTarget = null },
            )
        }

        // ---- Delete confirmation (destructive) ----
        deleteTarget?.let { game ->
            AccelaDialog(
                title = tr("Delete ${game.name}?", "Excluir ${game.name}?"),
                body = tr(
                    "This deletes the files (${game.sizeLabel}) in ${game.path}. This cannot be undone.",
                    "Isso apaga os arquivos (${game.sizeLabel}) em ${game.path}. Não dá para desfazer.",
                ),
                confirmLabel = tr("Delete", "Excluir"),
                dismissLabel = tr("Keep", "Manter"),
                destructive = true,
                icon = Icons.Rounded.Delete,
                onConfirm = {
                    ctrl.deleteGame(game)
                    deleteTarget = null
                    // The page of a game that no longer exists shrinks away.
                    if (detailsGame?.id == game.id) detailsGame = null
                },
                onDismiss = { deleteTarget = null },
                extraContent = {
                    MonospaceValuePanel(value = game.path, label = tr("Folder", "Pasta"))
                },
            )
        }

    }
}

// ---------------------------------------------------------------------------------------------
// Header, spotlight, find bar
// ---------------------------------------------------------------------------------------------

/** What can be done with the whole Library. The dock already says where this is, and has the Companion. */
@Composable
private fun LibraryTools(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    updates: UpdatesUiState?,
    onOpenUpdates: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (updates != null) UpdatesPill(ui = updates, onClick = onOpenUpdates) else Spacer(Modifier.width(1.dp))
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = refreshing,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) },
                label = "library-refresh",
            ) { busy ->
                if (busy) {
                    LoadingIndicator(modifier = Modifier.size(40.dp), color = scheme.primary)
                } else {
                    AccelaSmallIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = tr("Rescan library", "Reescanear biblioteca"),
                        onClick = onRefresh,
                        size = 48.dp,
                        iconSize = 22.dp,
                    )
                }
            }
        }
    }
}

private const val FIRST_SCAN_DELAY_MS = 1_200L
private const val RETURN_SCAN_DELAY_MS = 600L

private val SpotlightCorner = 32.dp

/** The most recent game, cinematic: wide cover (no shading over the photo), title + play below. */
@Composable
private fun LibrarySpotlight(
    game: LibraryGameUi,
    wide: Boolean,
    busy: Boolean,
    showPlay: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    coverModifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val glow = LocalAccelaColors.current.glowRose
    val content: @Composable (Modifier) -> Unit = { m ->
        Box(
            modifier = m
                .then(coverModifier)
                .expressiveClickable(pressedScale = PressDefaults.Card, shape = RoundedCornerShape(SpotlightCorner), onClickLabel = tr("View details for ${game.name}", "Ver detalhes de ${game.name}"), onClick = onOpen),
        ) {
            CoverArt(game = game, modifier = Modifier.fillMaxSize())
            if (busy) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp),
                    color = scheme.primary,
                    trackColor = Color.Black.copy(alpha = 0.45f),
                )
            }
        }
    }
    val meta: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = softBreakName(game.name),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 26.sp),
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(tr("Latest", "Mais recente"), game.installedAtLabel?.substringBefore(' '), game.sizeLabel).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (showPlay && game.ready) PlayCookieButton(game = game, size = 64.dp, enabled = !busy, onClick = onPlay)
        }
    }
    if (wide) {
        Row(
            modifier = Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(glow.copy(alpha = 0.10f), Color.Transparent)), RoundedCornerShape(36.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            content(Modifier.weight(1.2f).coverRatio())
            meta(Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content(Modifier.fillMaxWidth().coverRatio())
            meta(Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        }
    }
}

/** M3E cookie play button (Metrolist-style springy press, Confirm haptic). */
@Composable
private fun PlayCookieButton(game: LibraryGameUi, size: Dp, enabled: Boolean, onClick: () -> Unit) {
    val haptics = LocalAccelaHaptics.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val rotation by animateFloatAsState(if (pressed) 18f else 0f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "cookie-spin")
    FilledIconButton(
        onClick = {
            haptics.perform(AccelaHaptic.Confirm)
            onClick()
        },
        enabled = enabled,
        shape = MaterialShapes.Cookie9Sided.toShape(),
        interactionSource = source,
        colors = IconButtonDefaults.filledIconButtonColors(),
        modifier = Modifier
            .size(size)
            .pressScale(source, PressDefaults.Icon)
            .graphicsLayer { rotationZ = rotation }
            .semantics { contentDescription = tr("Open ${game.name}", "Abrir ${game.name}") },
    ) {
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(size * 0.46f).graphicsLayer { rotationZ = -rotation },
        )
    }
}

@Composable
private fun LibraryFindBar(
    state: LibraryUiState,
    fieldFocused: Boolean,
    onFocusChange: (Boolean) -> Unit,
    onQuery: (String) -> Unit,
    onFilter: (LibraryFilter) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onExit: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AccelaSearchField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            fieldModifier = Modifier.onFocusChanged { onFocusChange(it.hasFocus || it.isFocused) },
            placeholder = tr("Search the library…", "Buscar na biblioteca…"),
            bringIntoView = false,
            leadingContent = {
                AnimatedContent(
                    targetState = fieldFocused || state.query.isNotEmpty(),
                    transitionSpec = {
                        (fadeIn(tween(140)) + scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f))) togetherWith
                            (fadeOut(tween(100)) + scaleOut(targetScale = 0.6f))
                    },
                    label = "library-leading",
                ) { back ->
                    if (back) {
                        AccelaSmallIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = tr("Back", "Voltar"),
                            onClick = onExit,
                            container = Color.Transparent,
                            tint = scheme.onSurface,
                            size = 40.dp,
                            iconSize = 22.dp,
                        )
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = scheme.primary)
                    }
                }
            },
            trailing = if (state.query.isNotEmpty()) {
                {
                    AccelaSmallIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = tr("Clear search", "Limpar busca"),
                        onClick = { onQuery("") },
                        container = Color.Transparent,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                }
            } else {
                null
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryFilter.entries.forEach { filter ->
                AccelaChip(
                    text = filter.label,
                    selected = state.filter == filter,
                    onClick = { onFilter(filter) },
                    count = when (filter) {
                        LibraryFilter.ALL -> state.totalCount
                        LibraryFilter.READY -> state.readyCount
                        LibraryFilter.NO_GOLDBERG -> state.noGoldbergCount
                    },
                    height = 40.dp,
                )
            }
            Spacer(Modifier.width(4.dp))
            AccelaSegmented(
                options = LibrarySort.entries,
                selected = state.sort,
                onSelect = onSort,
                label = { it.label },
                height = 40.dp,
                modifier = Modifier.width(232.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Cards
// ---------------------------------------------------------------------------------------------

/**
 * Long game folder names like `Balatro-SteamRIP.com` have no spaces, so Compose would break them
 * mid-word. A zero-width space after `-`, `_`, `.` and `/` gives natural break opportunities.
 */
internal fun softBreakName(name: String): String = buildString(name.length + 8) {
    name.forEach { ch ->
        append(ch)
        if (ch == '-' || ch == '_' || ch == '.' || ch == '/') append('\u200B')
    }
}

private val CardCorner = 22.dp

/** The game in focus is tinted and outlined. */
@Composable
private fun libraryCardLook(focused: Boolean): CardLook {
    val scheme = MaterialTheme.colorScheme
    return CardLook(
        corner = CardCorner,
        color = if (focused) scheme.secondaryContainer else scheme.surfaceContainerLow,
        border = if (focused) BorderStroke(2.dp, scheme.primary) else null,
    )
}

@Composable
private fun LibraryCoverCard(
    game: LibraryGameUi,
    version: UpdateView,
    work: LibraryWork?,
    look: CardLook,
    showQuickOpen: Boolean,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    menu: @Composable ColumnScope.() -> Unit,
) {
    val busy = work != null
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 30.dp else look.corner, spring(dampingRatio = 0.6f, stiffness = 500f), label = "card-corner")
    val haptics = LocalAccelaHaptics.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(source, PressDefaults.Card)
            .clip(RoundedCornerShape(corner))
            .combinedClickable(
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onOpen()
                },
                onLongClick = {
                    haptics.perform(AccelaHaptic.LongPress)
                    onMenuOpen()
                },
                onClickLabel = tr("View details for ${game.name}", "Ver detalhes de ${game.name}"),
                onLongClickLabel = tr("Open actions for ${game.name}", "Abrir ações de ${game.name}"),
            ),
        shape = RoundedCornerShape(corner),
        color = look.color,
        border = look.border,
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().coverRatio()) {
                CoverArt(game = game, modifier = Modifier.fillMaxSize())
                if (showQuickOpen && game.ready && !busy) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                        PlayCookieButton(game = game, size = 44.dp, enabled = true, onClick = onPlay)
                    }
                }
                if (busy) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        color = scheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.45f),
                    )
                }
                game.download?.let {
                    DownloadWave(it, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp))
                }
                if (game.settled && !game.hasMeta && !game.goldberg) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(extra.warning)
                            .semantics { contentDescription = tr("Folder without ACCELA data", "Pasta sem dados do ACCELA") },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = softBreakName(game.name),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CardStatusLine(game, LibraryStatus.of(game, work))
                    if (game.settled) {
                        CardVersionLine(view = version, buildId = game.buildId)
                    } else {
                        CardDetailLine(
                            when {
                                game.unfinished && game.download == null -> tr("Download it again", "Baixe de novo")
                                game.download?.isUpdate == true -> version.builds ?: game.sizeLabel
                                game.sizeBytes > 0L -> game.sizeLabel
                                else -> tr("New game", "Jogo novo")
                            },
                        )
                    }
                }
                Box {
                    AccelaSmallIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = tr("More actions for ${game.name}", "Mais ações de ${game.name}"),
                        onClick = onMenuOpen,
                        container = Color.Transparent,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = onMenuDismiss,
                        shape = RoundedCornerShape(24.dp),
                        containerColor = scheme.surfaceContainerHigh,
                        content = menu,
                    )
                }
            }
        }
    }
}

/** What the game is up to. Another state fades in; the percentage just counts. */
@Composable
private fun CardStatusLine(game: LibraryGameUi, status: LibraryStatus) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val color by animateColorAsState(
        when {
            status.working -> scheme.primary
            status == LibraryStatus.READY -> extra.success
            status == LibraryStatus.NOT_READY -> scheme.onSurfaceVariant
            else -> extra.warning
        },
        tween(300),
        label = "card-status-dot",
    )
    // The first one that fits: on a narrow card the state matters more than the size.
    val lines = if (game.settled) listOf("${status.label} · ${game.sizeLabel}", status.label) else listOf(status.labelFor(game))
    AnimatedContent(
        targetState = status to lines,
        contentKey = { it.first },
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(110)) },
        label = "card-status",
    ) { (_, options) ->
        var fit by remember(options) { mutableIntStateOf(0) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            CardDetailLine(options[fit]) { overflows -> if (overflows && fit < options.lastIndex) fit++ }
        }
    }
}

@Composable
private fun CardDetailLine(text: String, onFit: (overflows: Boolean) -> Unit = {}) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { onFit(it.hasVisualOverflow) },
    )
}

/** How far the download is, over the cover it is bringing. Still while nobody can see it. */
@Composable
private fun DownloadWave(download: LibraryDownload, modifier: Modifier = Modifier) {
    val visible = surfaceVisible()
    val progress = download.percent?.let { it / 100f }
    if (progress == null && !visible) return
    val color = MaterialTheme.colorScheme.primary
    val track = Color.Black.copy(alpha = 0.45f)
    AccelaProgressBar(
        progress = progress,
        modifier = modifier,
        trackColor = track,
        fillStart = color,
        active = visible,
        indeterminateColor = color,
        indeterminateTrack = track,
    )
}

@Composable
private fun LibraryCardSkeleton(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = scheme.surfaceContainerLow) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .coverRatio()
                    .background(scheme.surfaceContainerHigh)
                    .tonalPlaceholder(scheme.primary, 0.12f),
            )
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth(0.8f).height(13.dp).clip(RoundedCornerShape(7.dp)).background(scheme.surfaceContainerHigh))
                Box(Modifier.fillMaxWidth(0.45f).height(13.dp).clip(RoundedCornerShape(7.dp)).background(scheme.surfaceContainerHigh))
            }
        }
    }
}

@Composable
private fun GameMenuItems(
    /** Null while the folder isn't a whole game. */
    openLabel: String?,
    fix: CompatibilityFix?,
    onFix: (CompatibilityFix) -> Unit,
    onDetails: () -> Unit,
    onPlay: () -> Unit,
    onOpenFolder: () -> Unit,
    onCopyPath: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current

    @Composable
    fun Item(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, onClick: () -> Unit) {
        DropdownMenuItem(
            text = {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (danger) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (danger) scheme.error else scheme.onSurface,
                )
            },
            leadingIcon = {
                Icon(icon, contentDescription = null, tint = if (danger) scheme.error else scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            },
            onClick = {
                haptics.perform(if (danger) AccelaHaptic.Reject else AccelaHaptic.Tap)
                onClick()
            },
            modifier = Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(16.dp)),
        )
    }
    if (openLabel != null) Item(openLabel, Icons.Rounded.PlayArrow, onClick = onPlay)
    if (fix == CompatibilityFix.APPLY) Item(fix.label, Icons.Rounded.Build, onClick = { onFix(fix) })
    Item(tr("View details", "Ver detalhes"), Icons.Rounded.AutoAwesome, onClick = onDetails)
    Item(tr("Open folder", "Abrir pasta"), Icons.Rounded.FolderOpen, onClick = onOpenFolder)
    Item(tr("Copy path", "Copiar caminho"), Icons.Rounded.ContentCopy, onClick = onCopyPath)
    Item(tr("Share path", "Compartilhar caminho"), Icons.Rounded.Share, onClick = onShare)
    if (onDelete == null) return
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = scheme.outlineVariant.copy(alpha = 0.5f))
    if (fix == CompatibilityFix.REMOVE) Item(fix.label, Icons.Rounded.Undo, onClick = { onFix(fix) })
    Item(tr("Delete game…", "Excluir jogo…"), Icons.Rounded.Delete, danger = true, onClick = onDelete)
}

/** Steam header (see [com.tachibanalabs.accela.ui.components.GameArt]) or the Lain/monogram fallback (Lain art, never a generic icon). */
@Composable
private fun CoverArt(game: LibraryGameUi, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var failed by remember(game.headerUrl) { mutableStateOf(false) }
    Box(modifier = modifier.background(scheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val url = game.headerUrl
        if (!url.isNullOrBlank() && !failed) {
            AsyncImage(
                model = remember(url, context) { ImageRequest.Builder(context).data(url).crossfade(240).build() },
                contentDescription = tr("Cover of ${game.name}", "Capa de ${game.name}"),
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(scheme.primaryContainer.copy(alpha = 0.8f), scheme.surfaceContainerHigh, Color.Black))),
            ) {
                // The whole portrait beside the letters: cropped behind them it was neither.
                LainGif(
                    gifRes = R.raw.downloading_lain8,
                    contentScale = ContentScale.Fit,
                    alpha = 0.6f,
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(1f).padding(6.dp),
                )
                Text(
                    text = monogramFor(game.name),
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 20.dp),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                    color = scheme.onPrimaryContainer,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// States
// ---------------------------------------------------------------------------------------------

@Composable
private fun LibraryPermissionState(root: String, onGrant: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val extra = LocalAccelaColors.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(32.dp),
        color = extra.warningContainer.copy(alpha = 0.42f),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(52.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(extra.warning.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = extra.warning, modifier = Modifier.size(26.dp))
            }
            Text(
                text = tr("ACCELA needs access to your files", "O ACCELA precisa acessar seus arquivos"),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
            )
            Text(
                text = tr(
                    "To list and open the games in ${StoragePaths.displayPath(root)}, grant the app access to the device files in system settings.",
                    "Para listar e abrir os jogos em ${StoragePaths.displayPath(root)}, conceda acesso aos arquivos do aparelho nas configurações do app.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccelaButton(text = tr("Grant access", "Conceder acesso"), onClick = onGrant, style = AccelaButtonStyle.PRIMARY, height = 48.dp)
                AccelaButton(text = tr("Try again", "Tentar de novo"), onClick = onRetry, style = AccelaButtonStyle.OUTLINED, height = 48.dp)
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    onPickZip: (() -> Unit)?,
    onSearchHubcap: (() -> Unit)?,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
        EmptyState(
            gifRes = R.raw.downloading_lain9,
            title = tr("Your library is empty", "Sua biblioteca está vazia"),
            body = tr(
                "Games you download show up here. Open them in GameNative, GameHub or DroidDeck.",
                "Os jogos que você baixar aparecem aqui. Abra no GameNative, no GameHub ou no DroidDeck.",
            ),
            gifHeight = 250.dp,
            action = {
                if (onPickZip != null || onSearchHubcap != null) {
                    Column(modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (onSearchHubcap != null) {
                            AccelaButton(
                                text = tr("Search games", "Buscar jogos"),
                                onClick = onSearchHubcap,
                                icon = Icons.Rounded.Search,
                                style = AccelaButtonStyle.PRIMARY,
                                height = 56.dp,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (onPickZip != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                AccelaButton(
                                    text = tr("Pick a zip", "Escolher um zip"),
                                    onClick = onPickZip,
                                    icon = Icons.Rounded.FolderOpen,
                                    style = AccelaButtonStyle.TONAL,
                                    height = 56.dp,
                                    modifier = Modifier.weight(1f),
                                )
                                AccelaSmallIconButton(
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = tr("Rescan library", "Reescanear biblioteca"),
                                    onClick = onRescan,
                                    size = 56.dp,
                                    iconSize = 24.dp,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = tr("Pick a zip on Home or search for a game on Hubcap.", "Escolha um zip no Início ou busque um jogo no Hubcap."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            },
        )
    }
}

@Composable
private fun LibraryNoResultsState(query: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LainGif(gifRes = R.raw.downloading_lain5, contentScale = ContentScale.Fit, modifier = Modifier.height(110.dp))
        Text(
            text = tr("Nothing here", "Nada por aqui"),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = if (query.isBlank()) {
                tr("No game matches this filter.", "Nenhum jogo passa por este filtro.")
            } else {
                tr("No game found for “$query”.", "Nenhum jogo encontrado para “$query”.")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        AccelaButton(
            text = tr("Clear search and filters", "Limpar busca e filtros"),
            onClick = onClear,
            style = AccelaButtonStyle.TONAL,
            icon = Icons.Rounded.Close,
            height = 48.dp,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Game page (grown out of the card)
// ---------------------------------------------------------------------------------------------

@Composable
private fun LibraryGameDetail(
    game: LibraryGameUi,
    version: UpdateView,
    updateEnabled: Boolean,
    onUpdateAction: (UpdateAction) -> Unit,
    work: LibraryWork?,
    /** The manual compatibility action this game can take now, if any. */
    fix: CompatibilityFix?,
    onFix: (CompatibilityFix) -> Unit,
    onBack: () -> Unit,
    /** Installed runners by name; null = not known yet. */
    runners: List<String>?,
    onPlay: () -> Unit,
    onChooseRunner: () -> Unit,
    onOpenFolder: () -> Unit,
    onCopyPath: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    /** How the game runs on this device, according to other people. Draws nothing when off. */
    community: @Composable () -> Unit = {},
) {
    val busy = work != null || game.download != null
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val context = LocalContext.current
    // The host already clears the status bar (the page grows inside it), so no second top inset.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight && maxWidth >= 600.dp
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val cover: @Composable (Modifier) -> Unit = { m ->
            CoverArt(game = game, modifier = m.clip(RoundedCornerShape(32.dp)))
        }
        // Same header/action language as the Hubcap focus (FocusHeadline + M3E action group).
        val gameStatus = LibraryStatus.of(game, work)
        val status = when (gameStatus) {
            LibraryStatus.APPLYING, LibraryStatus.REMOVING, LibraryStatus.DELETING, LibraryStatus.PREPARING, LibraryStatus.CLEANING -> com.tachibanalabs.accela.ui.stage.FocusStatusView(gameStatus.detailLabel, Icons.Rounded.AutoAwesome, com.tachibanalabs.accela.ui.stage.FocusStatusView.Tone.BUSY)
            LibraryStatus.DOWNLOADING, LibraryStatus.UPDATING -> com.tachibanalabs.accela.ui.stage.FocusStatusView(gameStatus.detailLabel, Icons.Rounded.Download, com.tachibanalabs.accela.ui.stage.FocusStatusView.Tone.BUSY)
            LibraryStatus.INCOMPLETE -> com.tachibanalabs.accela.ui.stage.FocusStatusView(gameStatus.detailLabel, Icons.Rounded.Warning, com.tachibanalabs.accela.ui.stage.FocusStatusView.Tone.NEUTRAL)
            LibraryStatus.NO_COMPATIBILITY -> com.tachibanalabs.accela.ui.stage.FocusStatusView(gameStatus.detailLabel, Icons.Rounded.AutoAwesome, com.tachibanalabs.accela.ui.stage.FocusStatusView.Tone.NEUTRAL)
            LibraryStatus.READY -> com.tachibanalabs.accela.ui.stage.FocusStatusView(gameStatus.detailLabel, Icons.Rounded.Check, com.tachibanalabs.accela.ui.stage.FocusStatusView.Tone.ACCENT)
            LibraryStatus.NOT_READY -> com.tachibanalabs.accela.ui.stage.FocusStatusView(gameStatus.detailLabel, Icons.Rounded.Schedule, com.tachibanalabs.accela.ui.stage.FocusStatusView.Tone.NEUTRAL)
        }
        val ctaView = com.tachibanalabs.accela.ui.stage.FocusCtaView(
            label = if (busy || !game.settled) gameStatus.labelFor(game) else openLabel(runners),
            icon = if (gameStatus == LibraryStatus.INCOMPLETE) Icons.Rounded.Warning else Icons.Rounded.PlayArrow,
            caption = "",
            status = status,
        )
        val headline: @Composable () -> Unit = {
            com.tachibanalabs.accela.ui.stage.FocusHeadline(
                title = softBreakName(game.name),
                status = status,
                // The status chip says the outcome; how it got there is not the user's problem.
                metaChips = emptyList(),
                accent = scheme.primary,
                titleSize = if (wide) 32 else 34,
                titleLines = 3,
            )
        }
        val actions: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // One item of the outer column: the panel takes its own gap with it when it folds away.
                Column {
                    MissingFixPanel(visible = fix == CompatibilityFix.APPLY, onApply = { onFix(CompatibilityFix.APPLY) })
                    UnfinishedPanel(visible = gameStatus == LibraryStatus.INCOMPLETE)
                    // A game that isn't whole yet has no version to compare.
                    AnimatedVisibility(
                        visible = game.settled || game.download?.isUpdate == true,
                        enter = fadeIn(tween(220)) + expandVertically(AccelaMotion.morph()),
                        exit = fadeOut(tween(140)) + shrinkVertically(AccelaMotion.morph()),
                    ) {
                        GameVersionPanel(view = version, enabled = updateEnabled, onAction = onUpdateAction)
                    }
                }
                com.tachibanalabs.accela.ui.stage.FocusActionGroup(
                    cta = when {
                        busy -> com.tachibanalabs.accela.ui.stage.FocusCta.FETCHING
                        game.settled -> com.tachibanalabs.accela.ui.stage.FocusCta.PLAY
                        else -> com.tachibanalabs.accela.ui.stage.FocusCta.UNAVAILABLE
                    },
                    view = ctaView,
                    fill = game.download?.percent?.let { it / 100f },
                    accent = scheme.primary,
                    onAccent = scheme.onPrimary,
                    enabled = !busy && game.settled,
                    onPrimary = onPlay,
                    height = 60.dp,
                    fillWidth = true,
                    // With several runners the button itself asks; with one, this is the way to its instructions.
                    side = com.tachibanalabs.accela.ui.stage.FocusSide.RUNNERS.takeIf { runners?.size == 1 && !busy && game.settled },
                    onSide = { onChooseRunner() },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AccelaButton(text = tr("Folder", "Pasta"), onClick = onOpenFolder, icon = Icons.Rounded.FolderOpen, style = AccelaButtonStyle.TONAL, modifier = Modifier.weight(1f), height = 48.dp, contentPadding = PaddingValues(horizontal = 8.dp))
                    AccelaButton(text = tr("Share", "Compartilhar"), onClick = onShare, icon = Icons.Rounded.Share, style = AccelaButtonStyle.TONAL, modifier = Modifier.weight(1f), height = 48.dp, contentPadding = PaddingValues(horizontal = 8.dp))
                }
            }
        }
        val facts: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (wide) 3 else 2,
                ) {
                    FactTile(tr("Size", "Tamanho"), game.sizeLabel, Modifier.weight(1f))
                    FactTile(tr("Installed", "Instalado"), game.installedAtLabel?.takeIf { game.settled || game.hasMeta } ?: "—", Modifier.weight(1f))
                    FactTile("AppID", game.appId ?: "—", Modifier.weight(1f), mono = true)
                    FactTile("Build", game.buildId ?: "—", Modifier.weight(1f), mono = true)
                }
                MonospaceValuePanel(
                    value = game.path,
                    label = tr("Path", "Caminho"),
                    onCopied = { copyText(context, game.path, tr("ACCELA — path", "ACCELA — caminho")) },
                )
                AccelaButton(
                    text = tr("Copy path", "Copiar caminho"),
                    onClick = onCopyPath,
                    icon = Icons.Rounded.ContentCopy,
                    style = AccelaButtonStyle.GHOST,
                    height = 44.dp,
                )
                if (game.settled && !game.hasMeta) {
                    Text(
                        text = tr(
                            "ACCELA has no saved data for this folder, so some details may be missing.",
                            "O ACCELA não tem dados salvos desta pasta, então alguns detalhes podem faltar.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.dimText,
                    )
                }
                if (fix == CompatibilityFix.REMOVE) {
                    AccelaButton(
                        text = fix.label,
                        onClick = { onFix(fix) },
                        icon = Icons.Rounded.Undo,
                        style = AccelaButtonStyle.GHOST,
                        height = 44.dp,
                    )
                }
                AccelaButton(
                    text = tr("Delete game…", "Excluir jogo…"),
                    onClick = onDelete,
                    icon = Icons.Rounded.Delete,
                    style = AccelaButtonStyle.DANGER,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
        }

        Column(Modifier.fillMaxSize()) {
            com.tachibanalabs.accela.ui.stage.FocusTopBar(
                onBack = onBack,
                source = com.tachibanalabs.accela.ui.stage.FocusSource(tr("Library", "Biblioteca"), Icons.Rounded.LibraryMusic),
                accent = scheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = navBottom + 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        cover(Modifier.fillMaxWidth().coverRatio())
                        headline()
                        actions()
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = navBottom + 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        community()
                        facts()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = navBottom + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    cover(Modifier.fillMaxWidth().coverRatio())
                    headline()
                    actions()
                    community()
                    facts()
                }
            }
        }
    }
}

/** Only on games without compatibility: what is missing and the way to add it. Folds away once applied. */
@Composable
private fun MissingFixPanel(visible: Boolean, onApply: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) fadeIn(snap()) else fadeIn(tween(220)) + expandVertically(spring(dampingRatio = 0.9f, stiffness = 380f)),
        exit = if (reduced) fadeOut(snap()) else fadeOut(tween(140)) + shrinkVertically(spring(dampingRatio = 1f, stiffness = 380f)),
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = tr(
                        "This game has no compatibility yet, so it may not open.",
                        "Este jogo ainda está sem compatibilidade e pode não abrir.",
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                )
                AccelaButton(
                    text = CompatibilityFix.APPLY.label,
                    onClick = onApply,
                    icon = Icons.Rounded.Build,
                    style = AccelaButtonStyle.TONAL,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
        }
    }
}

/** Only on what a download left halfway: why it can't be opened and the way to finish it. */
@Composable
private fun UnfinishedPanel(visible: Boolean) {
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + expandVertically(AccelaMotion.morph()),
        exit = fadeOut(tween(140)) + shrinkVertically(AccelaMotion.morph()),
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = tr(
                    "This download stopped before the end. Download the game again from Search to finish it, or delete the folder.",
                    "Este download parou antes do fim. Baixe o jogo de novo pela Busca para terminar, ou exclua a pasta.",
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

/** The community card of the game page and the sheet behind it. */
@Composable
private fun LibraryCommunity(app: AppController, game: LibraryGameUi) {
    // Only this game's community data: a running download updates the app state several times a second.
    val focus by remember(app, game.appId) {
        app.state.map { it.communityOf(game.appId) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(remember(app, game.appId) { app.state.value.communityOf(game.appId) })
    var open by remember(game.id) { mutableStateOf(false) }
    var report by remember(game.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(focus?.appId) { focus?.let { app.community.open(it.appId) } }
    val shown = focus ?: return
    val scheme = MaterialTheme.colorScheme
    CommunityCard(
        focus = shown,
        actions = app.community,
        accent = scheme.primary,
        previews = 2,
        onOpen = {
            report = it
            open = true
        },
        container = scheme.surfaceContainer,
        border = null,
    )
    if (open) {
        CommunitySheet(
            focus = shown,
            title = game.name,
            actions = app.community,
            accent = scheme.primary,
            initialReport = report,
            onDismiss = { open = false },
        )
    }
}

/** Quick-facts tile (like the focus rework): label + value; raw ids use monospace (data). */
@Composable
private fun FactTile(label: String, value: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHigh, modifier = modifier.heightIn(min = 68.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Text(
                text = value,
                style = if (mono) MaterialTheme.typography.monoValue.copy(fontSize = 13.sp) else MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
