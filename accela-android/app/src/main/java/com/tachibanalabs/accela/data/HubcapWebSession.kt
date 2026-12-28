package com.tachibanalabs.accela.data

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings

/**
 * Sessão do WebView de verificação Cloudflare do Hubcap.
 *
 * O Hubcap responde hoje `403` com `cf-mitigated: challenge` ("Just a moment…") para clientes
 * HTTP. A UI abre um WebView in-app em [verificationUrl] (`https://hubcapmanifest.com`), o
 * usuário resolve o desafio e o `cf_clearance` fica no [CookieManager] do WebView. A partir daí:
 *
 * ```kotlin
 * val webSession = HubcapWebSession(context)
 * val api = HubcapApi(sessionProvider = { webSession.current() })   // ou current() ?: capture()
 * // ao abrir a tela Hubcap e ao concluir o desafio (main thread):
 * webSession.capture()
 * ```
 *
 * [capture] lê `CookieManager.getCookie("https://hubcapmanifest.com")` + o User-Agent padrão do
 * WebView (o mesmo usado na página do desafio; não sobrescreva o UA do WebView) e guarda em
 * [current]. O [HubcapApi] envia esses valores como `Cookie` e `User-Agent` em todas as chamadas
 * enquanto a sessão estiver ativa. Nada é persistido em disco além do próprio CookieManager.
 *
 * Também é possível usar `capture()` direto no `sessionProvider`; ele é tolerante a threads
 * (falhas do CookieManager fora da main thread não derrubam a chamada — apenas não enviam cookies).
 */
class HubcapWebSession(
    context: Context,
    private val siteUrl: String = HUBCAP_SITE_URL,
) {
    private val appContext: Context = context.applicationContext

    @Volatile
    private var cached: HubcapSession? = null

    /** URL a carregar no WebView de verificação. */
    fun verificationUrl(): String = siteUrl.trimEnd('/') + "/"

    /** User-Agent padrão do WebView (o mesmo da página do desafio). */
    fun defaultUserAgent(): String =
        runCatching { WebSettings.getDefaultUserAgent(appContext) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_HUBCAP_USER_AGENT

    /**
     * Captura User-Agent + cookies atuais do [CookieManager] e atualiza [current].
     * Chame na main thread (ao entrar na tela Hubcap e em `onWebVerificationSolved`).
     */
    fun capture(): HubcapSession {
        val cookieHeader = runCatching {
            val manager = CookieManager.getInstance()
            runCatching { manager.setAcceptCookie(true) }
            manager.getCookie(siteUrl)
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val session = HubcapSession(userAgent = defaultUserAgent(), cookieHeader = cookieHeader)
        cached = session
        // Garante que o cf_clearance sobreviva ao próximo restart do processo.
        runCatching { if (cookieHeader != null) CookieManager.getInstance().flush() }
        return session
    }

    /** Última sessão capturada (ou `null` se [capture] ainda não foi chamado). */
    fun current(): HubcapSession? = cached

    /** `true` se o CookieManager já tem um `cf_clearance` para o site. */
    fun hasClearanceCookie(): Boolean {
        val header = cached?.cookieHeader
            ?: runCatching { CookieManager.getInstance().getCookie(siteUrl) }.getOrNull()
        return header?.contains("cf_clearance", ignoreCase = true) == true
    }

    /** Limpa cookies do WebView (útil em "Sair"/debug) e zera a sessão em cache. */
    fun clear() {
        cached = null
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    /**
     * Provider pronto para [HubcapApi]: usa a sessão capturada; se ainda não houver, tenta capturar.
     * Prefira chamar [capture] na main thread e usar `{ webSession.current() }` quando possível.
     */
    fun sessionProvider(): () -> HubcapSession? = { current() ?: capture() }
}
