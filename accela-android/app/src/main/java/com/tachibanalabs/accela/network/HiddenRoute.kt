package com.tachibanalabs.accela.network

import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.conscrypt.Conscrypt
import org.conscrypt.DomainEncryptionMode
import org.conscrypt.NetworkSecurityPolicy
import org.conscrypt.metrics.CertificateTransparencyVerificationReason

/** Another way to one site, for networks that don't let people reach it. */
interface SiteRoute {
    /** Goes before the usual way: it is what worked a moment ago. */
    val first: Boolean

    /** The usual way hasn't been working here. */
    val expected: Boolean

    /** Finds out where the site is. False = there is no such way right now. */
    suspend fun ready(): Boolean

    /** [base] going by this way. */
    fun over(base: OkHttpClient): OkHttpClient

    /** What [ready] found is old or wrong. */
    fun forget()

    /** Which way reached the site. */
    fun worked(hidden: Boolean)
}

/**
 * Providers block a site by its name, in two places: the DNS answer and the first message of the secure
 * connection, where the name goes in the clear. Here the address is asked over HTTPS from public resolvers,
 * by number, and that first message goes encrypted with the key the site publishes (ECH). It goes straight to
 * the same server, with its own certificate checked as always: nobody is in between.
 *
 * Android only does the second part from version 17 on, so the app brings its own TLS for it.
 */
class HiddenRoute(
    private val host: String,
    private val memory: Memory,
    private val resolvers: List<String> = RESOLVERS,
    lookup: OkHttpClient = AccelaHttp.lookup,
    private val clock: () -> Long = System::currentTimeMillis,
) : SiteRoute {
    /** When the hidden way was last the one that worked; 0 = the usual one does. Kept between launches. */
    interface Memory {
        var hiddenSinceMs: Long
    }

    private val lookup = lookup
    private val turn = Mutex()

    @Volatile
    private var site: HiddenSite? = null
    private var foundAtMs = 0L

    /** The same as [Memory.hiddenSinceMs], only while the app is open. */
    @Volatile
    private var hiddenNowMs = 0L

    private val dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            site?.addresses?.takeIf { hostname == host } ?: Dns.SYSTEM.lookup(hostname)
    }

    private val trust by lazy { HidingTrustManager(systemTrust()) { site?.key != null } }
    private val sockets by lazy {
        val tls = SSLContext.getInstance("TLS", Conscrypt.newProvider()).apply { init(null, arrayOf(trust), null) }
        HidingSocketFactory(tls.socketFactory) { site?.key }
    }

    override val first: Boolean get() = hiddenNowMs != 0L && clock() - hiddenNowMs in 0 until STAY_MS
    override val expected: Boolean get() = first || clock() - memory.hiddenSinceMs in 0 until REMEMBER_MS

    override suspend fun ready(): Boolean = turn.withLock {
        if (site != null && clock() - foundAtMs in 0 until KEEP_MS) return@withLock true
        val found = resolvers.map { url -> flow { emit(find(url)) } }.merge().firstOrNull { it != null }
        if (found != null) {
            site = found
            foundAtMs = clock()
        }
        found != null
    }

    override fun over(base: OkHttpClient): OkHttpClient = base.newBuilder().dns(dns).sslSocketFactory(sockets, trust).build()

    override fun forget() {
        foundAtMs = 0L
    }

    override fun worked(hidden: Boolean) {
        if (hidden) {
            // From the first time on, not the last: the usual way gets its chance even if the app is never closed.
            if (!first) hiddenNowMs = clock()
            memory.hiddenSinceMs = clock()
        } else {
            hiddenNowMs = 0L
            if (memory.hiddenSinceMs != 0L) memory.hiddenSinceMs = 0L
        }
    }

    private suspend fun find(resolver: String): HiddenSite? {
        // One answer has everything when the site publishes it; the plain address is for when it doesn't.
        val service = ask(resolver, "HTTPS")?.let(DnsAnswers::service)
        val addresses = service?.addresses.orEmpty().ifEmpty { ask(resolver, "A")?.let(DnsAnswers::addresses).orEmpty() }
        return if (addresses.isEmpty()) null else HiddenSite(addresses, service?.key)
    }

    private suspend fun ask(resolver: String, type: String): String? = suspendCancellableCoroutine { cont ->
        val url = resolver.toHttpUrl().newBuilder().addQueryParameter("name", host).addQueryParameter("type", type).build()
        val call = lookup.newCall(Request.Builder().url(url).header("Accept", "application/dns-json").build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resume(null)
            override fun onResponse(call: Call, response: Response) =
                cont.resume(response.use { r -> runCatching { r.body.string().takeIf { r.isSuccessful } }.getOrNull() })
        })
    }

    private companion object {
        /** By number: a name would need the very DNS that doesn't answer. */
        val RESOLVERS = listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/resolve", "https://9.9.9.9:5053/dns-query")

        /** The site changes its key every few hours and takes the last ones for a while. */
        const val KEEP_MS = 60L * 60 * 1000

        /** After this, or when the app is opened again, the usual way goes first again. */
        const val STAY_MS = 30L * 60 * 1000

        /** For this long it is known that the usual way may not work, and it isn't waited for as much. */
        const val REMEMBER_MS = 7L * 24 * 60 * 60 * 1000

        fun systemTrust(): X509ExtendedTrustManager =
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }
                .trustManagers.filterIsInstance<X509ExtendedTrustManager>().first()
    }
}

/** Where the site is and the key that hides its name ([key] null = it doesn't publish one). */
internal class HiddenSite(val addresses: List<InetAddress>, val key: ByteArray?)

/** Reads the JSON public resolvers answer with (JVM-tested). */
internal object DnsAnswers {
    private const val A = 1
    private const val HTTPS = 65
    private const val PARAM_IPV4 = 4
    private const val PARAM_ECH = 5
    private val json = Json { ignoreUnknownKeys = true }

    fun addresses(text: String): List<InetAddress> = records(text, A).mapNotNull(::ipv4)

    /** The site's own record: its addresses and key, in either of the two ways resolvers write it. */
    fun service(text: String): HiddenSite? = records(text, HTTPS).firstNotNullOfOrNull { data ->
        if (data.startsWith("\\#")) raw(data) else written(data)
    }

    private fun records(text: String, type: Int): List<String> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        return (root["Answer"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { (it["type"] as? JsonPrimitive)?.intOrNull == type }
            .mapNotNull { (it["data"] as? JsonPrimitive)?.contentOrNull }
    }

    /** `1 . alpn=h3,h2 ipv4hint=104.21.2.22,172.67.128.153 ech=AEX+…` */
    private fun written(data: String): HiddenSite? {
        val params = data.split(' ').drop(2).associate { it.substringBefore('=') to it.substringAfter('=', "").trim('"') }
        return site(
            params["ipv4hint"].orEmpty().split(',').mapNotNull(::ipv4),
            params["ech"]?.let { runCatching { java.util.Base64.getDecoder().decode(it) }.getOrNull() },
        )
    }

    /** `\# 127 00 01 00 …`: the record as it travels. Priority, name, then key, length and value of each parameter. */
    private fun raw(data: String): HiddenSite? = runCatching {
        val hex = data.removePrefix("\\#").trim().substringAfter(' ').replace(" ", "")
        val bytes = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        fun at(i: Int) = bytes[i].toInt() and 0xFF
        fun two(i: Int) = (at(i) shl 8) or at(i + 1)
        var i = 2
        while (at(i) != 0) i += at(i) + 1
        i++
        var addresses = emptyList<InetAddress>()
        var key: ByteArray? = null
        while (i + 4 <= bytes.size) {
            val value = bytes.copyOfRange(i + 4, i + 4 + two(i + 2))
            when (two(i)) {
                PARAM_IPV4 -> addresses = value.toList().chunked(4).filter { it.size == 4 }.map { InetAddress.getByAddress(it.toByteArray()) }
                PARAM_ECH -> key = value
            }
            i += 4 + value.size
        }
        site(addresses, key)
    }.getOrNull()

    private fun site(addresses: List<InetAddress>, key: ByteArray?) =
        if (addresses.isEmpty() && key == null) null else HiddenSite(addresses, key?.takeIf { it.isNotEmpty() })

    /** Only numbers: never a name that would be looked up. */
    private fun ipv4(text: String): InetAddress? {
        val parts = text.split('.').map { it.toIntOrNull() ?: return null }
        return if (parts.size == 4 && parts.all { it in 0..255 }) InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() }) else null
    }
}

/** The system's own certificate check. The app's TLS asks it whether to hide the name. Found by reflection: see proguard-rules.pro. */
internal class HidingTrustManager(private val system: X509ExtendedTrustManager, private val hide: () -> Boolean) : X509ExtendedTrustManager() {
    private val policy = object : NetworkSecurityPolicy {
        // With a key it is hidden or there is no connection: never in the clear by accident.
        override fun getDomainEncryptionMode(hostname: String?) = if (hide()) DomainEncryptionMode.REQUIRED else DomainEncryptionMode.DISABLED
        override fun isCertificateTransparencyVerificationRequired(hostname: String?) = false
        override fun getCertificateTransparencyVerificationReason(hostname: String?) = CertificateTransparencyVerificationReason.UNKNOWN
    }

    @Suppress("unused")
    fun getNetworkSecurityPolicy(): NetworkSecurityPolicy = policy

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = system.checkServerTrusted(chain, authType)
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) = system.checkServerTrusted(chain, authType, socket)
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) = system.checkServerTrusted(chain, authType, engine)
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = system.checkClientTrusted(chain, authType)
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) = system.checkClientTrusted(chain, authType, socket)
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) = system.checkClientTrusted(chain, authType, engine)
    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
}

/** Gives every connection the site's key. */
internal class HidingSocketFactory(private val tls: SSLSocketFactory, private val key: () -> ByteArray?) : SSLSocketFactory() {
    private fun Socket.hidden() = apply { key()?.let { Conscrypt.setEchConfigList(this as SSLSocket, it) } }

    override fun getDefaultCipherSuites(): Array<String> = tls.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = tls.supportedCipherSuites
    override fun createSocket(): Socket = tls.createSocket().hidden()
    override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket = tls.createSocket(s, host, port, autoClose).hidden()
    override fun createSocket(host: String, port: Int): Socket = tls.createSocket(host, port).hidden()
    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = tls.createSocket(host, port, localHost, localPort).hidden()
    override fun createSocket(host: InetAddress, port: Int): Socket = tls.createSocket(host, port).hidden()
    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = tls.createSocket(address, port, localAddress, localPort).hidden()
}
