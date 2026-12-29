@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.ui.components.TypingField
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.accelaTopInset
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.toShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.ImeAction
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.util.StoragePaths
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.tachibanalabs.accela.ui.components.expressiveSelectable
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.util.StorageVolumes
import com.tachibanalabs.accela.util.VolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Folders of one place, read off the main thread. Null = Android didn't let us read it. */
private data class FolderListing(val place: FolderPlace, val folders: List<FolderEntry>?)

private data class FolderEntry(val name: String, val path: String, val writable: Boolean)

private fun readFolders(place: FolderPlace): FolderListing = FolderListing(
    place,
    runCatching { File(place.path).listFiles() }.getOrNull()
        ?.filter { it.isDirectory && !it.name.startsWith(".") }
        ?.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        ?.map { FolderEntry(it.name, it.absolutePath, !place.volume.isReadOnly && it.canWrite()) },
)

private fun isFolder(path: String): Boolean = File(path).isDirectory

/**
 * Folder picker over the volumes of the device (internal storage, SD card, USB). Used by Settings →
 * Destination folder and by the first-run setup.
 *
 * - One chip per volume; folders, breadcrumb and "up" stay inside the open one ([FolderNavigation]).
 * - "Use this folder" returns only after a real write in it ([DestinationGate]); picks are the real
 *   absolute path (e.g. `/storage/1A2B-3C4D/Games/ACCELA`).
 * - "Use default" is always the internal `<primary>/Games/ACCELA`.
 */
@Composable
fun FolderPickerDialog(
    initialPath: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val scope = rememberCoroutineScope()
    val haptics = LocalAccelaHaptics.current
    val reduced = rememberReducedMotion()
    val gate = rememberDestinationGate()

    var volumes by remember { mutableStateOf<List<VolumeInfo>>(emptyList()) }
    var place by remember { mutableStateOf<FolderPlace?>(null) }
    var listing by remember { mutableStateOf<FolderListing?>(null) }
    var cardRemoved by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var createError by remember { mutableStateOf<String?>(null) }

    // The volumes now and every time a card comes or goes.
    LaunchedEffect(context) {
        StorageVolumes.changes(context).onStart { emit(Unit) }.collect {
            val found = withContext(Dispatchers.IO) { StorageVolumes.list(context) }
            val open = place
            val followed = open?.let { FolderNavigation.follow(it, found) }
            volumes = found
            if (open != null && followed == null) {
                cardRemoved = true
                gate.clear()
                creating = false
            }
            place = followed ?: withContext(Dispatchers.IO) { FolderNavigation.start(initialPath.takeIf { open == null }, found, ::isFolder) }
        }
    }
    LaunchedEffect(place, gate.returns) {
        place?.let { listing = withContext(Dispatchers.IO) { readFolders(it) } }
    }

    fun go(to: FolderPlace) {
        place = to
        creating = false
        createError = null
        cardRemoved = false
        gate.clear()
    }

    val here = place
    val canGoUp = here != null && !here.atRoot

    fun goUp() {
        if (here != null) go(FolderNavigation.up(here))
    }

    BackHandler {
        when {
            creating -> {
                creating = false
                createError = null
            }
            canGoUp -> goUp()
            else -> onDismiss()
        }
    }

    // Breadcrumb: SD card › Games › ACCELA — every crumb is a jump target.
    val crumbs = remember(here) { here?.let(FolderNavigation::crumbs).orEmpty() }
    val createFolder: () -> Unit = {
        val name = newFolderName.trim()
        when {
            here == null -> Unit
            name.isEmpty() -> createError = tr("Type a folder name.", "Digite um nome para a pasta.")
            name.contains('/') || name == "." || name == ".." -> createError = tr("Invalid name: don't use \"/\".", "Nome inválido: não use \"/\".")
            else -> scope.launch {
                val target = File(here.path, name)
                val ok = withContext(Dispatchers.IO) { runCatching { target.isDirectory || target.mkdirs() || target.isDirectory }.getOrDefault(false) }
                if (ok) {
                    haptics.perform(AccelaHaptic.Confirm)
                    newFolderName = ""
                    go(here.copy(path = target.absolutePath))
                } else {
                    // The card knows better why: no permission, read-only, full.
                    gate.explain(here.path) { createError = tr("Couldn't create this folder. Try another name.", "Não foi possível criar esta pasta. Tente outro nome.") }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = palette.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .accelaTopInset()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(6.dp))
                AccelaBackHeader(
                    title = tr("Pick a folder", "Escolher pasta"),
                    subtitle = tr("Where your games are saved", "Onde seus jogos são salvos"),
                    onBack = onDismiss,
                    actions = {
                        FilledTonalIconButton(
                            onClick = {
                                haptics.perform(AccelaHaptic.Expand)
                                creating = !creating
                                createError = null
                                newFolderName = ""
                            },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = tr("New folder", "Nova pasta"))
                        }
                    },
                )
                Spacer(Modifier.height(14.dp))

                VolumeChips(
                    volumes = volumes,
                    selectedRoot = here?.volume?.root,
                    onSelect = { volume ->
                        if (volume.root != here?.volume?.root) {
                            scope.launch { go(withContext(Dispatchers.IO) { FolderNavigation.open(volume, ::isFolder) }) }
                        }
                    },
                )
                AnimatedVisibility(
                    visible = cardRemoved,
                    enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
                    exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
                ) {
                    Text(
                        tr("The card was removed. This is the internal storage.", "O cartão foi removido. Este é o armazenamento interno."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = extra.warning,
                        modifier = Modifier.padding(start = 4.dp, top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Spacer(Modifier.height(10.dp))

                // Breadcrumb chips + up.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(
                        onClick = {
                            haptics.perform(AccelaHaptic.Tap)
                            goUp()
                        },
                        enabled = canGoUp,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(Icons.Outlined.ArrowUpward, contentDescription = tr("Go up one folder", "Subir uma pasta"))
                    }
                    val crumbScroll = rememberScrollState()
                    LaunchedEffect(crumbs.size) { crumbScroll.animateScrollTo(crumbScroll.maxValue) }
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(crumbScroll),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        crumbs.forEachIndexed { i, crumb ->
                            val last = i == crumbs.lastIndex
                            Surface(
                                shape = PillShape,
                                color = if (last) palette.primaryContainer else palette.surfaceContainerHigh,
                                contentColor = if (last) palette.onPrimaryContainer else palette.onSurfaceVariant,
                                modifier = Modifier.clip(PillShape).expressiveClickable(enabled = !last, pressedScale = PressDefaults.Chip) {
                                    if (here != null) go(here.copy(path = crumb.path))
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (i == 0 && here != null) Icon(volumeIcon(here.volume), contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(crumb.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                            }
                            if (!last) Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // New folder: the field grows in place (keyboard-aware; Done creates).
                AnimatedVisibility(
                    visible = creating,
                    enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) + fadeIn(),
                    exit = shrinkVertically(spring(dampingRatio = 0.95f, stiffness = 500f)) + fadeOut(),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        shape = RoundedCornerShape(28.dp),
                        color = palette.surfaceContainerLow,
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            TypingField { typing ->
                                OutlinedTextField(
                                    value = newFolderName,
                                    onValueChange = {
                                        newFolderName = it
                                        createError = null
                                    },
                                    label = { Text(tr("New folder name", "Nome da nova pasta")) },
                                    placeholder = { Text(tr("e.g. MyGames", "ex.: MeusJogos")) },
                                    leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                                    isError = createError != null,
                                    supportingText = createError?.let { e -> { Text(e) } },
                                    singleLine = true,
                                    shape = RoundedCornerShape(18.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { createFolder() }),
                                    modifier = typing.fillMaxWidth(),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                FilledTonalButton(
                                    onClick = {
                                        haptics.perform(AccelaHaptic.Tap)
                                        creating = false
                                        newFolderName = ""
                                        createError = null
                                    },
                                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) { Text(tr("Cancel", "Cancelar")) }
                                Button(
                                    onClick = createFolder,
                                    shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                                    modifier = Modifier.weight(1.3f).height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Create and open", "Criar e abrir"), maxLines = 1)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                // Folder list: shared-axis morph — deeper folders and later volumes slide in from the
                // end, the way back from the start.
                Surface(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    shape = RoundedCornerShape(28.dp),
                    color = palette.surfaceContainerLow,
                ) {
                    AnimatedContent(
                        targetState = listing,
                        contentKey = { it?.place?.path },
                        transitionSpec = {
                            if (reduced) {
                                fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                            } else {
                                val from = initialState?.place
                                val to = targetState?.place
                                val dir = if (from == null || to == null || FolderNavigation.forward(from, to, volumes)) 1 else -1
                                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 420f)) { dir * it / 5 } + fadeIn(tween(200, delayMillis = 40))) togetherWith
                                    (slideOutHorizontally(spring(dampingRatio = 0.95f, stiffness = 520f)) { -dir * it / 6 } + fadeOut(tween(120)))
                            }
                        },
                        label = "folder-list",
                    ) { shown ->
                        val folders = shown?.folders
                        if (shown == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                        } else if (folders.isNullOrEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(Modifier.size(72.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(palette.secondaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = palette.onSecondaryContainer, modifier = Modifier.size(32.dp))
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(if (folders == null) tr("Can't open this folder", "Não dá para abrir esta pasta") else tr("No subfolders here", "Nenhuma subpasta aqui"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                Text(
                                    if (folders == null) tr("Android didn't let ACCELA read it.", "O Android não deixou o ACCELA ler.")
                                    else tr("Use this folder or create a new one.", "Use esta pasta ou crie uma nova."),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(folders, key = { it.path }) { dir ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(20.dp))
                                            .expressiveClickable(pressedScale = PressDefaults.Row) {
                                                go(FolderPlace(shown.place.volume, dir.path))
                                            }
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Box(
                                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(palette.primaryContainer.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = palette.onPrimaryContainer, modifier = Modifier.size(22.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dir.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                if (dir.writable) tr("Writable", "Gravável") else tr("Read-only", "Somente leitura"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (dir.writable) palette.onSurfaceVariant else palette.error,
                                            )
                                        }
                                        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                DestinationIssueCard(gate, Modifier.padding(bottom = 12.dp))
                // Where the games will land (raw path = technical data → monospace).
                Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceContainerHigh.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.SportsEsports, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("Games will be saved in", "Os jogos serão salvos em"), style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                            Text(
                                "${here?.let { StoragePaths.displayPath(it.path) }.orEmpty()}/<${tr("Game", "Jogo")}>",
                                style = MaterialTheme.typography.monoSmall.copy(fontSize = 12.5.sp),
                                color = palette.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalButton(
                        onClick = {
                            haptics.perform(AccelaHaptic.Tap)
                            onPick(StoragePaths.defaultDestination())
                        },
                        shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                        modifier = Modifier.weight(0.86f).height(56.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Use default", "Usar padrão"), maxLines = 1)
                    }
                    Button(
                        onClick = { here?.let { gate.submit(it.path, onPick) } },
                        enabled = here != null && !gate.checking,
                        shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp),
                        modifier = Modifier.weight(1.14f).height(56.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (gate.checking) tr("Checking…", "Verificando…") else tr("Use this folder", "Usar esta pasta"), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private fun volumeIcon(volume: VolumeInfo): ImageVector =
    if (volume.isPrimary) Icons.Outlined.PhoneAndroid else Icons.Outlined.SdStorage

/** One M3E pill per volume; the open one grows to show its free space. */
@Composable
private fun VolumeChips(volumes: List<VolumeInfo>, selectedRoot: String?, onSelect: (VolumeInfo) -> Unit) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        volumes.forEach { volume ->
            val selected = volume.root == selectedRoot
            val container by animateColorAsState(if (selected) palette.primaryContainer else palette.surfaceContainerHigh, AccelaMotion.morph(), label = "volume-container")
            val content by animateColorAsState(if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant, AccelaMotion.morph(), label = "volume-content")
            val corner by animateDpAsState(if (selected) 20.dp else 28.dp, AccelaMotion.morph(), label = "volume-corner")
            val shape = RoundedCornerShape(corner)
            Surface(
                shape = shape,
                color = container,
                contentColor = content,
                modifier = Modifier.clip(shape).expressiveSelectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(volume) }),
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 56.dp).animateContentSize(AccelaMotion.morph()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(volumeIcon(volume), contentDescription = null, modifier = Modifier.size(22.dp))
                    Column {
                        Text(volume.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        val detail = when {
                            volume.isReadOnly -> tr("Read-only", "Somente leitura")
                            selected -> volume.freeBytes?.let { tr("${formatBytes(it)} free", "${formatBytes(it)} livres") }
                            else -> null
                        }
                        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
            }
        }
    }
}
