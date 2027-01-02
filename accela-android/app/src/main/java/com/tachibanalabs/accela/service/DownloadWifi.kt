package com.tachibanalabs.accela.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/**
 * When to turn the Wi-Fi back on under a download. Apps that save battery on handhelds switch it off with the
 * screen: only that is undone, never what the person does with the device in hand, and it is given back at the end.
 */
internal class WifiKeeper {
    private var downloading = false
    private var wasOn = false
    private var tries = 0

    /** The Wi-Fi is on because of this download. */
    private var ours = false

    fun begin(wifiOn: Boolean) {
        downloading = true
        wasOn = wasOn || wifiOn
    }

    /** True when it has to be turned on again. */
    fun onWifi(on: Boolean, screenOn: Boolean, airplane: Boolean): Boolean {
        if (on) {
            wasOn = true
            return false
        }
        if (screenOn || airplane) {
            // Somebody wants it off.
            wasOn = false
            ours = false
            return false
        }
        if (!downloading || !wasOn || tries >= MAX_TRIES) return false
        tries++
        ours = true
        return true
    }

    /** Whoever turned it off brings it back with the screen, and is in charge again. */
    fun onScreenOn() {
        tries = 0
        ours = false
    }

    /** True when it has to go off again, as it was found. */
    fun end(screenOn: Boolean): Boolean {
        val giveBack = ours && !screenOn
        downloading = false
        wasOn = false
        ours = false
        tries = 0
        return giveBack
    }

    private companion object {
        /** In one go with the screen off: something that insists gets its way. */
        const val MAX_TRIES = 5
    }
}

/** [WifiKeeper] on a device. Everything runs on the main thread. */
internal object DownloadWifi {
    /** Lets whoever is turning it off finish. */
    private const val SETTLE_MS = 2_000L

    /** The next download of the queue may be about to start. */
    private const val END_MS = 5_000L

    private val main = Handler(Looper.getMainLooper())
    private val keeper = WifiKeeper()
    private var app: Context? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) {
                main.removeCallbacks(turnOn)
                keeper.onScreenOn()
                return
            }
            when (intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)) {
                WifiManager.WIFI_STATE_ENABLED -> keeper.onWifi(on = true, screenOn = screenOn(context), airplane = false)
                WifiManager.WIFI_STATE_DISABLED ->
                    if (keeper.onWifi(on = false, screenOn = screenOn(context), airplane = airplane(context))) main.postDelayed(turnOn, SETTLE_MS)
            }
        }
    }

    private val turnOn = Runnable { app?.let { set(it, true) } }

    private val finish = Runnable {
        val context = app ?: return@Runnable
        main.removeCallbacks(turnOn)
        if (keeper.end(screenOn(context))) set(context, false)
        runCatching { context.unregisterReceiver(receiver) }
        app = null
    }

    fun start(context: Context) {
        main.removeCallbacks(finish)
        if (app == null) {
            app = context.applicationContext
            runCatching {
                // Both only come from the system.
                app?.registerReceiver(receiver, IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION).apply { addAction(Intent.ACTION_SCREEN_ON) })
            }
        }
        keeper.begin(wifi(context)?.isWifiEnabled == true)
    }

    fun stop() {
        val context = app ?: return
        main.removeCallbacks(finish)
        runCatching {
            context.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "accela:wifi").acquire(END_MS * 2)
        }
        main.postDelayed(finish, END_MS)
    }

    private fun wifi(context: Context): WifiManager? = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    @Suppress("DEPRECATION") // Android still lets apps made for 9 and older do it, as ACCELA is.
    private fun set(context: Context, on: Boolean) {
        runCatching { wifi(context)?.setWifiEnabled(on) }
    }

    private fun screenOn(context: Context): Boolean = context.getSystemService(PowerManager::class.java)?.isInteractive != false

    private fun airplane(context: Context): Boolean = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
}
