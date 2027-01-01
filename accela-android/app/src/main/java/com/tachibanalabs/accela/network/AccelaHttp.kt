package com.tachibanalabs.accela.network

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp client for the Hubcap API and Coil's network fetcher.
 * The UI/network layer can reuse [client] or build a derived one with interceptors
 * (for example to attach the Bearer API key and the Cloudflare session cookies).
 */
object AccelaHttp {
    val client: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

    /** Short questions that should not keep anyone waiting. */
    val lookup: OkHttpClient =
        client.newBuilder().connectTimeout(5, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS).build()
}
