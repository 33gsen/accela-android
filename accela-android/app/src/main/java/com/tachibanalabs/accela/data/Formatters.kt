package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
private val EN_US: Locale = Locale.US
private val BR_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", PT_BR)

/** Number locale follows the UI language (pt-BR comma decimals, English dot decimals). */
private val numberLocale: Locale
    get() = if (AppText.language == AppLanguage.PT_BR) PT_BR else EN_US

/**
 * "0.95 GB" / "18.40 MB" / "512 KB", or "0,95 GB" in Portuguese. The only place that turns bytes into
 * text: the same game must have the same size on every screen. [decimals] only for what isn't exact.
 */
fun formatBytes(bytes: Long, decimals: Int = 2): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    // 1000, not 1024: "0.98 GB" instead of a four-digit "1004 MB".
    while (value >= 1000.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return when {
        unit == 0 -> "${value.toLong()} B"
        value >= 100.0 -> String.format(numberLocale, "%.0f %s", value, units[unit])
        else -> String.format(numberLocale, "%.${decimals}f %s", value, units[unit])
    }
}

/** One decimal is plenty for something that changes every second ("18.4 MB/s"). */
fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "— MB/s"
    return "${formatBytes(bytesPerSecond, decimals = 1)}/s"
}

/**
 * Formata data ISO-8601 (`2026-12-16T21:02:00Z`) como `dd/MM/yyyy` (pt-BR), como no widget de
 * stats do ACCELA desktop. Entrada inválida → primeiros 10 caracteres; vazia → null.
 */
fun formatDateBr(iso: String?): String? {
    val text = iso?.trim().orEmpty()
    if (text.isEmpty()) return null
    val instant: Instant? = runCatching { Instant.parse(text) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
    return if (instant != null) {
        BR_DATE.format(instant.atOffset(java.time.ZoneOffset.UTC))
    } else {
        text.take(10)
    }
}

/** Converte epoch (segundos ou millis) ou ISO para `(isoUtc, epochMillis)`. */
internal fun parseTimestamp(element: kotlinx.serialization.json.JsonElement?): Pair<String, Long>? {
    if (element == null || element is kotlinx.serialization.json.JsonNull) return null
    if (element !is kotlinx.serialization.json.JsonPrimitive) return null
    val raw = element.content.trim()
    if (raw.isEmpty()) return null
    val numeric = raw.toLongOrNull()
    if (numeric != null) {
        val millis = if (numeric > 100_000_000_000L) numeric else numeric * 1000L
        val instant = runCatching { Instant.ofEpochMilli(millis) }.getOrNull() ?: return null
        return DateTimeFormatter.ISO_INSTANT.format(instant) to millis
    }
    val instant = runCatching { Instant.parse(raw) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
        ?: return null
    return DateTimeFormatter.ISO_INSTANT.format(instant) to instant.toEpochMilli()
}
