package com.tachibanalabs.accela.data

import kotlinx.serialization.json.JsonObject

/*
 * Hubcap API — modelos, constantes e erros tipados.
 *
 * Contrato (docs/PRODUCT_SPEC.md §5 + core/morrenus_api.py do ACCELA desktop):
 *   base  https://hubcapmanifest.com/api/v1
 *   auth  Authorization: Bearer <api key>  (e /user/stats também ?api_key=<key>)
 *   key   nunca embutida no APK; vem das preferências do usuário e nunca é logada.
 */

/** Base URL da API Hubcap (mesma do ACCELA desktop). */
const val HUBCAP_BASE_URL: String = "https://hubcapmanifest.com/api/v1"

/** Site do Hubcap: onde o usuário entra na conta e gera a chave (sempre no navegador). */
const val HUBCAP_SITE_URL: String = "https://hubcapmanifest.com"

/** O endereço do site como aparece para o usuário. */
val HUBCAP_SITE_HOST: String = HUBCAP_SITE_URL.substringAfter("://")

/** User-Agent padrão do cliente Android (injetável via construtor de [HubcapApi]). */
const val DEFAULT_HUBCAP_USER_AGENT: String = "ACCELA-Android/0.1 (Android; Hubcap client)"

/** Tamanho padrão de página na busca (`/library?limit=`). */
const val HUBCAP_SEARCH_PAGE_SIZE: Int = 100

/** Header Steam usado como capa dos resultados (Coil; placeholder se falhar). */
fun steamHeaderUrl(appId: String): String {
    val id = appId.trim()
    return if (id.isEmpty()) "" else "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$id/header.jpg"
}

/**
 * Normaliza a API key digitada pelo usuário: remove espaços/quebras de linha e um eventual
 * prefixo `Bearer ` colado por engano. Não altera o conteúdo do token.
 */
fun normalizeApiKey(raw: String?): String {
    var value = raw?.trim().orEmpty()
    if (value.equals("Bearer", ignoreCase = true)) return ""
    if (value.startsWith("Bearer ", ignoreCase = true)) {
        value = value.substring(7).trim()
    }
    return value.filterNot { it.isWhitespace() }
}

/**
 * Mascara a API key para exibição/logs. Nunca retorna a key completa.
 * Vazia → ""; curta (≤ 8) → só bullets; longa → 4 primeiros + 12 bullets + 4 últimos.
 */
fun maskApiKey(raw: String?): String {
    val key = normalizeApiKey(raw)
    if (key.isEmpty()) return ""
    return if (key.length <= 8) {
        "•".repeat(key.length.coerceAtLeast(4))
    } else {
        "${key.take(4)}${"•".repeat(12)}${key.takeLast(4)}"
    }
}

/** Remove a API key de textos técnicos antes de expor em exceções/logs. */
internal fun redactApiKey(text: String, apiKey: String?): String {
    val key = normalizeApiKey(apiKey)
    if (key.isEmpty() || key.length < 4) return text
    return text.replace(key, "***")
}

/** Jogo retornado por `GET /library` (já com extração tolerante de campos). */
data class HubcapGame(
    val appId: String,
    val name: String,
    val headerUrl: String = steamHeaderUrl(appId),
    val manifestAvailable: Boolean = true,
    val manifestSize: Long = 0L,
    val isDlc: Boolean = false,
    val isDemo: Boolean = false,
    val isTool: Boolean = false,
    val isServer: Boolean = false,
    val isSoundtrack: Boolean = false,
    /** `type`, `app_type`, `content_type`, `category`, `kind`, `tags`, `genres`, `categories`, `types` em minúsculas, separados por espaço. */
    val metaText: String = "",
    /** JSON original do resultado (diagnóstico / filtros extras). */
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    val hasAppId: Boolean get() = appId.isNotBlank()
    val displayName: String get() = name.ifBlank { "Unknown" }
}

/** Resultado bruto de [HubcapApi.searchGames] (paginado, sem filtros locais). */
data class HubcapSearchResponse(
    val games: List<HubcapGame>,
    /** `total_count` informado pela API (ou o total coletado, se ausente). */
    val totalCount: Int,
    /** Quantidade de itens coletados antes dos filtros (`games.size`). */
    val rawCount: Int,
    val pagesFetched: Int,
)

/** Resultado filtrado/ordenado/deduplicado para a UI (ver [HubcapFilters]). */
data class HubcapSearchResult(
    val query: String,
    val games: List<HubcapGame>,
    /** Total de itens retornados pela API antes dos filtros. */
    val rawTotal: Int,
    /** Itens escondidos (blacklist, variantes de mídia, manifest indisponível, sem AppID, duplicados). */
    val hiddenCount: Int,
    /** `total_count` da API. */
    val totalCount: Int,
)

/** `GET /user/stats` — tolerante a campos ausentes/variações de tipo. */
data class HubcapStats(
    val username: String? = null,
    val dailyUsage: Int = 0,
    /** Valor como veio da API (0 quando ausente); use [dailyLimitOrDefault] na UI. */
    val dailyLimit: Int = 0,
    val apiKeyUsageCount: Int = 0,
    val apiKeyExpiresAt: String? = null,
    val canMakeRequests: Boolean = true,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    /** Como no ACCELA desktop (`settings.py`), limite 0/ausente vira 100 na exibição. */
    val dailyLimitOrDefault: Int get() = if (dailyLimit > 0) dailyLimit else DEFAULT_DAILY_LIMIT

    val expiresNever: Boolean get() = apiKeyExpiresAt.isNullOrBlank()

    val dailyUsageFraction: Float?
        get() {
            val limit = dailyLimitOrDefault
            return if (limit > 0) (dailyUsage.toFloat() / limit.toFloat()).coerceIn(0f, 1f) else null
        }

    companion object {
        const val DEFAULT_DAILY_LIMIT: Int = 100
    }
}

/** `GET /health` (sem auth). */
data class HealthInfo(
    val status: String = "unknown",
    val healthy: Boolean = status.equals("healthy", ignoreCase = true),
    val version: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
)

/** Resultado de health check já classificado (usado por [HubcapRepository.checkHealth]). */
sealed interface HealthResult {
    data class Online(val info: HealthInfo) : HealthResult
    data class Unhealthy(val info: HealthInfo) : HealthResult
    data class CloudflareChallenge(val error: HubcapException.CloudflareChallenge) : HealthResult
    data class Offline(val error: HubcapException) : HealthResult
}

/** Sessão injetável no [HubcapApi] (User-Agent + cookies, ex.: `cf_clearance` capturado do WebView). */
data class HubcapSession(
    val userAgent: String? = null,
    val cookieHeader: String? = null,
)

/** Progresso do download do manifest zip. `bytesTotal`/`fraction` são nulos se o servidor não informar tamanho. */
data class DownloadProgress(
    val bytesDone: Long,
    val bytesTotal: Long? = null,
    val fraction: Float? = null,
) {
    val percent: Int? get() = fraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
}

/** Categoria estável do erro Hubcap (para `when` na UI sem depender de texto). */
enum class HubcapErrorKind {
    MISSING_API_KEY,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    RATE_LIMITED,
    SERVER_ERROR,
    HTTP_ERROR,
    CLOUDFLARE_CHALLENGE,
    INVALID_RESPONSE,
    NETWORK,
    CANCELLED,
    UNKNOWN,
}

/**
 * Exceção tipada da camada Hubcap. `message` é sempre a mensagem amigável em pt-BR (mesmas
 * mensagens do ACCELA desktop), `detail` guarda o detalhe técnico (já sanitizado, sem API key).
 */
sealed class HubcapException(
    message: String,
    val kind: HubcapErrorKind,
    val httpStatus: Int? = null,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause) {

    /** Mensagem amigável pronta para exibir na UI. */
    val userMessage: String get() = message ?: "Erro desconhecido no Hubcap."

    /** Texto técnico curto para logs/diagnóstico (nunca contém a API key). */
    val technical: String
        get() = buildString {
            append(kind.name)
            httpStatus?.let { append(" · HTTP ").append(it) }
            detail?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        }

    val isCloudflareChallenge: Boolean get() = this is CloudflareChallenge

    /** API key não configurada. */
    class MissingApiKey : HubcapException(
        message = "API key do Hubcap não configurada. Adicione sua chave do Hubcap em Ajustes → Conta.",
        kind = HubcapErrorKind.MISSING_API_KEY,
    )

    /** HTTP 401. */
    class Unauthorized(detail: String? = null) : HubcapException(
        message = "API key inválida ou ausente. Verifique suas credenciais em Ajustes.",
        kind = HubcapErrorKind.UNAUTHORIZED,
        httpStatus = 401,
        detail = detail,
    )

    /** HTTP 403 (sem challenge Cloudflare). */
    class Forbidden(detail: String? = null) : HubcapException(
        message = "Acesso negado. Sua conta pode estar bloqueada ou o AppID não está acessível.",
        kind = HubcapErrorKind.FORBIDDEN,
        httpStatus = 403,
        detail = detail,
    )

    /** HTTP 404. */
    class NotFound(detail: String? = null) : HubcapException(
        message = "Jogo não encontrado na biblioteca do Hubcap. O AppID pode estar incorreto ou não estar disponível.",
        kind = HubcapErrorKind.NOT_FOUND,
        httpStatus = 404,
        detail = detail,
    )

    /** HTTP 429. */
    class RateLimited(
        val retryAfterSeconds: Long? = null,
        detail: String? = null,
    ) : HubcapException(
        message = "Limite diário da API do Hubcap excedido. Tente novamente mais tarde.",
        kind = HubcapErrorKind.RATE_LIMITED,
        httpStatus = 429,
        detail = detail,
    )

    /** HTTP 5xx. */
    class ServerError(
        status: Int = 500,
        detail: String? = null,
    ) : HubcapException(
        message = "Erro no servidor do Hubcap. O manifest pode estar corrompido ou temporariamente indisponível.",
        kind = HubcapErrorKind.SERVER_ERROR,
        httpStatus = status,
        detail = detail,
    )

    /** Outros status HTTP não mapeados (ex.: 400, 422). */
    class HttpError(
        status: Int,
        detail: String? = null,
    ) : HubcapException(
        message = "O Hubcap respondeu com um erro inesperado (HTTP $status). Tente novamente.",
        kind = HubcapErrorKind.HTTP_ERROR,
        httpStatus = status,
        detail = detail,
    )

    /**
     * Cloudflare challenge (`cf-mitigated: challenge` ou HTML "Just a moment…" / challenge-platform).
     * NÃO é erro de API key: a UI deve oferecer "Abrir verificação" (WebView) + fallback de zip.
     */
    class CloudflareChallenge(
        status: Int = 403,
        val cfRay: String? = null,
        val bodySnippet: String? = null,
    ) : HubcapException(
        message = "O Hubcap bloqueou a requisição por verificação Cloudflare. Abra a verificação para continuar.",
        kind = HubcapErrorKind.CLOUDFLARE_CHALLENGE,
        httpStatus = status,
        detail = buildString {
            append("cf-mitigated: challenge")
            cfRay?.let { append(" · cf-ray ").append(it) }
        },
    )

    /** JSON inválido / resposta fora do contrato (ex.: HTML inesperado, corpo vazio). */
    class InvalidResponse(
        detail: String? = null,
        cause: Throwable? = null,
    ) : HubcapException(
        message = "Resposta inesperada do servidor do Hubcap. Tente novamente.",
        kind = HubcapErrorKind.INVALID_RESPONSE,
        detail = detail,
        cause = cause,
    )

    /** Falha de rede/timeout/SSL antes de obter uma resposta HTTP. */
    class Network(
        cause: Throwable,
        val isTimeout: Boolean = false,
    ) : HubcapException(
        message = if (isTimeout) {
            "Tempo esgotado ao falar com o Hubcap. Verifique sua conexão e tente novamente."
        } else {
            "Falha de conexão com o Hubcap. Verifique sua internet e tente novamente."
        },
        kind = HubcapErrorKind.NETWORK,
        detail = cause::class.java.simpleName + (cause.message?.take(160)?.let { ": $it" } ?: ""),
        cause = cause,
    )

    /** Corrotina cancelada durante a requisição/download. */
    class Cancelled(cause: Throwable? = null) : HubcapException(
        message = "Operação cancelada.",
        kind = HubcapErrorKind.CANCELLED,
        cause = cause,
    )

    /** Fallback para falhas inesperadas. */
    class Unknown(cause: Throwable? = null) : HubcapException(
        message = "Erro inesperado ao falar com o Hubcap.",
        kind = HubcapErrorKind.UNKNOWN,
        detail = cause?.let { it::class.java.simpleName + (it.message?.take(160)?.let { m -> ": $m" } ?: "") },
        cause = cause,
    )
}
