@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.accelaTopInset
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaHeaderIconButton
import com.tachibanalabs.accela.ui.components.AccelaInputField
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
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
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.text.input.ImeAction
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.WindowShape
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.util.StoragePaths
import java.io.File

/**
 * Directory picker restricted to the primary external storage (what the embedded proot engine
 * can see). Used by Ajustes → Pasta destino and by the first-run setup.
 *
 * - Navigate into folders, go up, create a new folder ("Nova pasta"), pick the current one
 *   ("Usar esta pasta") or jump to the generic default (`<primário>/Games/ACCELA`).
 * - Friendly paths are shown as `/sdcard/...` via [StoragePaths.displayPath]; picks return the
 *   real absolute path (e.g. `/storage/emulated/0/Games/ACCELA`).
 */
@Composable
fun FolderPickerDialog(
    initialPath: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val primaryRoot = remember { StoragePaths.primaryExternal() }
    val startDir = remember(initialPath) { resolveStartDir(initialPath, primaryRoot) }
    var current by remember { mutableStateOf(startDir) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var createError by remember { mutableStateOf<String?>(null) }

    val children = remember(current.absolutePath, refreshTick) {
        runCatching {
            current.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                ?: emptyList()
        }.getOrDefault(emptyList())
    }
    val canGoUp = current.absolutePath != primaryRoot.absolutePath && current.absolutePath.startsWith(primaryRoot.absolutePath)

    fun goUp() {
        if (canGoUp) {
            current = current.parentFile?.takeIf { it.absolutePath.startsWith(primaryRoot.absolutePath) } ?: primaryRoot
            creating = false
            createError = null
        }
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

    val haptics = LocalAccelaHaptics.current
    val reduced = rememberReducedMotion()
    val primaryPath = primaryRoot.absolutePath
    // Breadcrumb: /sdcard › Games › ACCELA — every crumb is a jump target.
    val crumbs = remember(current.absolutePath) {
        buildList {
            var f: File? = current
            while (f != null && f.absolutePath.startsWith(primaryPath)) {
                add(0, f)
                if (f.absolutePath == primaryPath) break
                f = f.parentFile
            }
        }
    }
    val createFolder: () -> Unit = {
        val name = newFolderName.trim()
        when {
            name.isEmpty() -> createError = tr("Type a folder name.", "Digite um nome para a pasta.")
            name.contains('/') || name == "." || name == ".." -> createError = tr("Invalid name: don't use \"/\".", "Nome inválido: não use \"/\".")
            else -> {
                val target = File(current, name)
                val ok = runCatching {
                    if (target.exists()) target.isDirectory else target.mkdirs() || target.isDirectory
                }.getOrDefault(false)
                if (ok) {
                    haptics.perform(AccelaHaptic.Confirm)
                    refreshTick++
                    current = target
                    creating = false
                    newFolderName = ""
                    createError = null
                } else {
                    haptics.perform(AccelaHaptic.Reject)
                    createError = tr("Could not create the folder here.", "Não foi possível criar a pasta aqui.")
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
                        crumbs.forEachIndexed { i, dir ->
                            val last = i == crumbs.lastIndex
                            val label = if (dir.absolutePath == primaryPath) "sdcard" else dir.name
                            Surface(
                                shape = PillShape,
                                color = if (last) palette.primaryContainer else palette.surfaceContainerHigh,
                                contentColor = if (last) palette.onPrimaryContainer else palette.onSurfaceVariant,
                                modifier = Modifier.clip(PillShape).expressiveClickable(enabled = !last, pressedScale = PressDefaults.Chip) {
                                    current = dir
                                    creating = false
                                    createError = null
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (i == 0) Icon(Icons.Outlined.SdStorage, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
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
                                modifier = Modifier.fillMaxWidth(),
                            )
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
                // Folder list: shared-axis morph — deeper slides in from the end, up from the start.
                var lastDepth by remember { mutableIntStateOf(crumbs.size) }
                val forward = crumbs.size >= lastDepth
                SideEffect { lastDepth = crumbs.size }
                Surface(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    shape = RoundedCornerShape(28.dp),
                    color = palette.surfaceContainerLow,
                ) {
                    AnimatedContent(
                        targetState = current.absolutePath to children,
                        contentKey = { it.first },
                        transitionSpec = {
                            if (reduced) {
                                fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                            } else {
                                val dir = if (forward) 1 else -1
                                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 420f)) { dir * it / 5 } + fadeIn(tween(200, delayMillis = 40))) togetherWith
                                    (slideOutHorizontally(spring(dampingRatio = 0.95f, stiffness = 520f)) { -dir * it / 6 } + fadeOut(tween(120)))
                            }
                        },
                        label = "folder-list",
                    ) { (_, dirs) ->
                        if (dirs.isEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(Modifier.size(72.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(palette.secondaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = palette.onSecondaryContainer, modifier = Modifier.size(32.dp))
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(tr("No subfolders here", "Nenhuma subpasta aqui"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                Text(
                                    tr("Use this folder or create a new one.", "Use esta pasta ou crie uma nova."),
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
                                items(dirs, key = { it.absolutePath }) { dir ->
                                    val writable = remember(dir) { dir.canWrite() }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(20.dp))
                                            .expressiveClickable(pressedScale = PressDefaults.Row) {
                                                current = dir
                                                creating = false
                                                createError = null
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
                                                if (writable) tr("Writable", "Gravável") else tr("Read-only", "Somente leitura"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (writable) palette.onSurfaceVariant else palette.error,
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
                // Where the games will land (raw path = technical data → monospace).
                Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceContainerHigh.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.SportsEsports, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("Games will be saved in", "Os jogos serão salvos em"), style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                            Text(
                                "${StoragePaths.displayPath(current.absolutePath)}/<${tr("Game", "Jogo")}>",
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
                        onClick = {
                            haptics.perform(AccelaHaptic.Confirm)
                            onPick(current.absolutePath)
                        },
                        shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp),
                        modifier = Modifier.weight(1.14f).height(56.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Use this folder", "Usar esta pasta"), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** Resolves the initial directory: existing path under primary → nearest existing ancestor → primary. */
private fun resolveStartDir(initialPath: String?, primaryRoot: File): File {
    val root = primaryRoot.absoluteFile
    if (initialPath.isNullOrBlank()) return root
    val resolved = runCatching { File(StoragePaths.resolvePrimaryAlias(initialPath)).absoluteFile }.getOrNull() ?: return root
    if (!StoragePaths.isUnderPrimary(resolved.absolutePath)) return root
    var cursor: File? = resolved
    while (cursor != null && cursor.absolutePath.startsWith(root.absolutePath)) {
        if (cursor.exists() && cursor.isDirectory) return cursor
        if (cursor.absolutePath == root.absolutePath) break
        cursor = cursor.parentFile
    }
    return root
}

