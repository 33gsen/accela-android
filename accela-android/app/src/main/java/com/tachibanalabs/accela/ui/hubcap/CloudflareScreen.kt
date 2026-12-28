@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.hubcap

import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.theme.eyebrow
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaLoadingLine
import com.tachibanalabs.accela.ui.components.AccelaPill
import com.tachibanalabs.accela.ui.components.Hairline
import com.tachibanalabs.accela.ui.components.CaptionLabel
import com.tachibanalabs.accela.ui.components.StatusBadge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.WindowShape

private const val HUBCAP_HOST = "https://hubcapmanifest.com"

/**
 * In-app WebView for the Cloudflare challenge (DESIGN_SPEC §10.2): loads hubcapmanifest.com,
 * lets the user solve the challenge (JS + DOM storage + cookies enabled), detects the
 * `cf_clearance` cookie and then lets the user retry the API call with the same session.
 * Purely on-demand: never auto-opened.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CloudflareScreen(
    onClose: () -> Unit,
    onVerified: () -> Unit,
    onPickZip: () -> Unit,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    var loading by remember { mutableStateOf(true) }
    var cookieReady by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun checkCookie() {
        val cookie = runCatching { CookieManager.getInstance().getCookie(HUBCAP_HOST) }.getOrNull().orEmpty()
        cookieReady = cookie.contains("cf_clearance")
    }

    BackHandler(onBack = onClose)

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webView?.stopLoading()
                webView?.destroy()
            }
            webView = null
        }
    }

    val haptics = LocalAccelaHaptics.current
    val reduced = rememberReducedMotion()
    // Verified → a soft confirm the moment the clearance cookie shows up.
    LaunchedEffect(cookieReady) { if (cookieReady) haptics.perform(AccelaHaptic.Confirm) }
    val phase = when {
        loadError != null -> VerifyPhase.ERROR
        cookieReady -> VerifyPhase.VERIFIED
        loading -> VerifyPhase.LOADING
        else -> VerifyPhase.WAITING
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .accelaTopInset()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        AccelaBackHeader(
            title = tr("Verify Hubcap", "Verificar o Hubcap"),
            subtitle = tr("Cloudflare challenge · your Hubcap key is fine", "Desafio Cloudflare · sua chave do Hubcap está ok"),
            onBack = onClose,
            actions = {
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onOpenBrowser()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = tr("Open in browser", "Abrir no navegador"))
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        // Live verification state: morphs loading → waiting → verified (or error).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val tone by animateColorAsState(
                when (phase) {
                    VerifyPhase.VERIFIED -> extra.success
                    VerifyPhase.ERROR -> palette.error
                    VerifyPhase.WAITING -> extra.warning
                    VerifyPhase.LOADING -> palette.primary
                },
                if (reduced) snap() else tween(320),
                label = "verify-tone",
            )
            Surface(shape = PillShape, color = tone.copy(alpha = 0.16f).compositeOver(palette.surfaceContainerHigh), contentColor = palette.onSurface) {
                AnimatedContent(
                    targetState = phase,
                    transitionSpec = {
                        if (reduced) fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                        else (fadeIn(tween(220, delayMillis = 60)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 2 }) using SizeTransform(clip = false)
                    },
                    label = "verify-phase",
                ) { p ->
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (p) {
                            VerifyPhase.LOADING -> LoadingIndicator(modifier = Modifier.size(20.dp), color = tone)
                            VerifyPhase.WAITING -> Icon(Icons.Outlined.Shield, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
                            VerifyPhase.VERIFIED -> Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
                            VerifyPhase.ERROR -> Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
                        }
                        Text(
                            text = when (p) {
                                VerifyPhase.LOADING -> tr("Loading the check…", "Carregando a verificação…")
                                VerifyPhase.WAITING -> tr("Solve the check below", "Resolva a verificação abaixo")
                                VerifyPhase.VERIFIED -> tr("Verified — you're through", "Verificado — pode seguir")
                                VerifyPhase.ERROR -> tr("Page failed to load", "A página não carregou")
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = tr(
                "Hubcap answered with a Cloudflare challenge. Solve it here; ACCELA retries with the same session (cookies + User-Agent).",
                "O Hubcap respondeu com um desafio Cloudflare. Resolva aqui; o ACCELA tenta de novo com a mesma sessão (cookies + User-Agent).",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        // The embedded browser as an M3E window: address pill on top, wavy progress while loading.
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF0A0A0B),
            border = BorderStroke(1.dp, palette.outlineVariant.copy(alpha = 0.5f)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(shape = PillShape, color = palette.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Text("hubcapmanifest.com", style = MaterialTheme.typography.bodyMedium, color = palette.onSurface, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        loadError = null
                        loading = true
                        webView?.reload()
                    }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = tr("Reload", "Recarregar"), tint = palette.onSurfaceVariant)
                    }
                }
                AnimatedVisibility(visible = loading) {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp))
                }
                Box(modifier = Modifier.fillMaxSize().padding(top = 4.dp).clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(android.graphics.Color.parseColor("#0A0A0B"))
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                settings.mediaPlaybackRequiresUserGesture = true
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                        loading = true
                                        loadError = null
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        loading = false
                                        checkCookie()
                                    }

                                    override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                        loadError = error?.description?.toString() ?: tr("Failed to load the page", "Falha ao carregar a página")
                                        loading = false
                                    }
                                }
                                loadUrl(HUBCAP_HOST)
                                webView = this
                            }
                        },
                        update = { view ->
                            webView = view
                            checkCookie()
                        },
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = loadError != null,
                        enter = fadeIn() + scaleIn(initialScale = 0.96f),
                        exit = fadeOut() + scaleOut(targetScale = 0.98f),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().background(palette.surfaceContainerLowest.copy(alpha = 0.94f)).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(Modifier.size(96.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(Color.Black), contentAlignment = Alignment.Center) {
                                LainGif(gifRes = R.raw.fauux_eye, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = tr("Couldn't load Hubcap here", "Não deu para carregar o Hubcap aqui"),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            // Raw WebView error: technical data.
                            Text(loadError.orEmpty(), style = MaterialTheme.typography.monoSmall, color = palette.onSurfaceVariant, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilledTonalButton(
                                    onClick = {
                                        haptics.perform(AccelaHaptic.Tap)
                                        loadError = null
                                        loading = true
                                        webView?.reload()
                                    },
                                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Try again", "Tentar de novo"))
                                }
                                FilledTonalButton(
                                    onClick = {
                                        haptics.perform(AccelaHaptic.Tap)
                                        onOpenBrowser()
                                    },
                                    shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Browser", "Navegador"))
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // Confirm lights up (accent) once the clearance cookie is detected; the zip fallback stays.
        val confirmColor by animateColorAsState(
            if (cookieReady) palette.primary else palette.secondaryContainer,
            if (reduced) snap() else tween(360),
            label = "verified-cta",
        )
        val confirmContent by animateColorAsState(
            if (cookieReady) palette.onPrimary else palette.onSecondaryContainer,
            if (reduced) snap() else tween(360),
            label = "verified-cta-content",
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val confirmSource = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    haptics.perform(AccelaHaptic.Confirm)
                    onVerified()
                },
                interactionSource = confirmSource,
                colors = ButtonDefaults.buttonColors(containerColor = confirmColor, contentColor = confirmContent),
                shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                modifier = Modifier.weight(1.1f).height(56.dp).pressScale(confirmSource),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("I've verified", "Já verifiquei"), fontWeight = FontWeight.Bold, maxLines = 1)
            }
            val zipSource = remember { MutableInteractionSource() }
            FilledTonalButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onPickZip()
                },
                interactionSource = zipSource,
                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp),
                modifier = Modifier.weight(1f).height(56.dp).pressScale(zipSource),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("I have the zip", "Já tenho o zip"), maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Text(
                text = tr("No internet or WebView blocked? Download the zip in the browser and choose the file.", "Sem internet ou WebView bloqueado? Baixe o zip no navegador e escolha o arquivo."),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

private enum class VerifyPhase { LOADING, WAITING, VERIFIED, ERROR }
