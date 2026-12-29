package com.tachibanalabs.accela.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaHaptics
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.util.DestinationAccess
import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.util.StoragePaths
import com.tachibanalabs.accela.util.StorageProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lets a folder through only after ACCELA wrote to it. Shared by the picker and by the typed path,
 * so both refuse for the same reasons and offer the same way out ([DestinationIssueCard]).
 */
@Stable
internal class DestinationGate(
    private val context: Context,
    private val scope: CoroutineScope,
    private val haptics: AccelaHaptics,
) {
    var issue by mutableStateOf<DestinationIssue?>(null)
        private set
    var checking by mutableStateOf(false)
        private set

    private var path: String? = null
    private var job: Job? = null
    private var permissionAsked = false

    /**
     * Grows every time the user is back from somewhere the access may have changed. Folders that
     * couldn't be read before have to be read again.
     */
    var returns by mutableIntStateOf(0)
        private set

    internal var requestPermission: () -> Unit = {}

    /** Checks [path] and hands back its real form when games can be saved there. */
    fun submit(path: String, onOk: (String) -> Unit) = check(StoragePaths.resolvePrimaryAlias(path)) { ok ->
        haptics.perform(if (ok) AccelaHaptic.Confirm else AccelaHaptic.Reject)
        if (ok) onOk(StoragePaths.resolvePrimaryAlias(path))
    }

    /** Explains why something in [path] failed. [onOther] when the folder itself is fine. */
    fun explain(path: String, onOther: () -> Unit) = check(path) { ok ->
        haptics.perform(AccelaHaptic.Reject)
        if (ok) onOther()
    }

    fun retry() {
        path?.let { check(it) { ok -> haptics.perform(if (ok) AccelaHaptic.Confirm else AccelaHaptic.Reject) } }
    }

    /** Another folder: what was said about the last one no longer applies. */
    fun clear() {
        job?.cancel()
        checking = false
        issue = null
        path = null
    }

    fun fix() {
        haptics.perform(AccelaHaptic.Tap)
        val opened = when (issue) {
            // Android stops showing the dialog after a "don't ask again": the app's page still works.
            DestinationIssue.NO_PERMISSION -> !permissionAsked && runCatching(requestPermission).isSuccess.also { permissionAsked = true }
            DestinationIssue.NEEDS_ALL_FILES -> StorageProbe.openAllFilesAccess(context)
            else -> true
        }
        if (!opened) StorageProbe.openAppSettings(context)
    }

    /** Back from the permission dialog or from Settings. */
    internal fun recheck() {
        returns++
        if (issue != null) path?.let { check(it) {} }
    }

    private fun check(path: String, then: (ok: Boolean) -> Unit) {
        job?.cancel()
        this.path = path
        checking = true
        job = scope.launch {
            val found = withContext(Dispatchers.IO) { DestinationAccess.check(context, path).issue }
            checking = false
            issue = found
            then(found == null)
        }
    }
}

@Composable
internal fun rememberDestinationGate(): DestinationGate {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalAccelaHaptics.current
    val gate = remember(context, haptics) { DestinationGate(context, scope, haptics) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { gate.recheck() }
    gate.requestPermission = { launcher.launch(StorageProbe.LEGACY_PERMISSIONS) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { gate.recheck() }
    return gate
}

/** Why the folder was refused, with the button that solves it. Grows in place, takes no room before. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DestinationIssueCard(gate: DestinationGate, modifier: Modifier = Modifier) {
    val extra = LocalAccelaColors.current
    val palette = MaterialTheme.colorScheme
    // Kept while the card closes, so it doesn't empty itself on the way out.
    var shown by remember { mutableStateOf(DestinationIssue.BLOCKED) }
    gate.issue?.let { shown = it }
    AnimatedVisibility(
        visible = gate.issue != null,
        enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
        exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(extra.warningContainer.copy(alpha = 0.45f))
                .animateContentSize(AccelaMotion.morph())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.Warning, contentDescription = null, tint = extra.warning, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(StorageCopy.title(shown), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text(StorageCopy.message(shown), style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StorageCopy.fixLabel(shown)?.let { label ->
                        AccelaButton(text = label, onClick = gate::fix, style = AccelaButtonStyle.PRIMARY, height = 44.dp, contentPadding = PaddingValues(horizontal = 14.dp), textStyle = MaterialTheme.typography.labelLarge)
                    }
                    AccelaButton(
                        text = if (gate.checking) tr("Checking…", "Verificando…") else tr("Try again", "Tentar de novo"),
                        onClick = gate::retry,
                        style = AccelaButtonStyle.GHOST,
                        height = 44.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        textStyle = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
