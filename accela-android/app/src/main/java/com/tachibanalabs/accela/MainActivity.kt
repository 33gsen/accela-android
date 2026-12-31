package com.tachibanalabs.accela

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tachibanalabs.accela.service.UPDATES_ROUTE
import com.tachibanalabs.accela.service.ensureAccelaNotificationChannels
import com.tachibanalabs.accela.ui.AccelaApp
import com.tachibanalabs.accela.ui.AppLaunch

/**
 * Single-Activity host for ACCELA.
 *
 * Edge-to-edge (dark system bars) and intent handling:
 *  - `ACTION_VIEW` / `ACTION_SEND` with a zip Uri → Home enqueues it;
 *  - QA/debug extras: `--es accela_route home|hubcap|library|settings|status|credits|depots|cloudflare|palco`
 *    and `--es accela_demo idle|running|processing|success|error|hubcap|settings|status`.
 *
 * Safety: nothing here auto-opens the Palco, starts a second screen, runs RootProbe or starts any
 * service. The second screen is opt-in in Ajustes (default OFF) and only opens from an explicit
 * user tap; `BuildConfig.SAFE_MODE` keeps that contract even if prefs are dirty (the Palco host is
 * gated in AccelaApp).
 */
class MainActivity : ComponentActivity() {

    private var launch by mutableStateOf(AppLaunch())
    private var intentNonce = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // ACCELA is a fullscreen, immersive app: hide the status and navigation bars on the main
        // screen too (the second screen was already full-bleed). Transient bars appear on swipe.
        runCatching {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            hideSystemBars()
        }
        // Canais criados com a Activity já iniciada: no Android 13 (targetSdk 28) é o gatilho
        // para o sistema exibir o pedido de permissão de notificações na primeira abertura.
        runCatching { ensureAccelaNotificationChannels(this) }
        consumeIntent(intent, again = savedInstanceState != null)
        setContent { AccelaApp(launch = launch) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        runCatching {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            WindowCompat.setDecorFitsSystemWindows(window, false)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?, again: Boolean = false) {
        if (intent == null) return
        val route = intent.getStringExtra(EXTRA_ROUTE)?.takeIf { it.isNotBlank() }
            // Android hands the same intent over again when the app comes back from Recents or is
            // recreated: the notification was tapped once.
            ?.takeUnless { it == UPDATES_ROUTE && (again || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) }
        val demo = intent.getStringExtra(EXTRA_DEMO)?.takeIf { it.isNotBlank() }
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }?.takeIf { it.scheme != null || it.path?.endsWith(".zip", ignoreCase = true) == true }
        if (route == null && demo == null && uri == null) return
        intentNonce += 1
        launch = AppLaunch(route = route, demo = demo, uris = listOfNotNull(uri), nonce = intentNonce)
    }

    companion object {
        const val EXTRA_ROUTE = "accela_route"
        const val EXTRA_DEMO = "accela_demo"
    }
}
