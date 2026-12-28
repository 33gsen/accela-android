package com.tachibanalabs.accela

import android.app.Application
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.tachibanalabs.accela.network.AccelaHttp
import com.tachibanalabs.accela.ui.i18n.AppText

/**
 * Application entry point: installs the process-wide Coil 3 image loader.
 *
 * Coil is configured with the GIF decoder (the ACCELA stage/hero uses animated Lain/Navi GIFs
 * from the design kit) and an OkHttp network fetcher for Steam header images. UI code can keep
 * using plain `AsyncImage(model = ...)`; no per-screen setup is required.
 */
class AccelaApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // English is the default UI language; the user can switch to Portuguese in Settings.
        AppText.init(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // The platform decoder (Android 9+) decodes off the main thread and draws at the GIF's
                // own pace. GifDecoder decodes on the main thread and redraws on every display frame.
                add(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AnimatedImageDecoder.Factory() else GifDecoder.Factory())
                add(OkHttpNetworkFetcherFactory(callFactory = { AccelaHttp.client }))
            }
            .crossfade(true)
            .build()
}
