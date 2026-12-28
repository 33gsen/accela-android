package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Number/byte/time formatting used across the UI (pt-BR comma decimals, English dot decimals). */
private val ptBr = Locale.Builder().setLanguage("pt").setRegion("BR").build()

/** English number formatting (dot decimal separator) used when the app language is English. */
private val enUs = Locale.US

private val numberLocale: Locale
    get() = if (AppText.language == AppLanguage.PT_BR) ptBr else enUs

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return if (unit == 0) "${bytes} B" else String.format(numberLocale, "%.1f %s", value, units[unit])
}

/** "≈ 4,9 GB": sizes published by Steam, not measured on this device. */
fun approxSize(bytes: Long): String = "≈ ${formatBytes(bytes)}"

/** "18,4 MB/s" — the ACCELA desktop shows one decimal for MB/s. */
fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "— MB/s"
    val mb = bytesPerSecond / (1024.0 * 1024.0)
    return if (mb >= 10.0) String.format(numberLocale, "%.1f MB/s", mb) else String.format(numberLocale, "%.1f MB/s", mb)
}

fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

fun formatInt(value: Int): String =
    if (AppText.language == AppLanguage.PT_BR) {
        String.format(ptBr, "%,d", value).replace(',', '.')
    } else {
        String.format(enUs, "%,d", value)
    }

fun formatPct(progress: Float?): String = if (progress == null) "—" else "${(progress.coerceIn(0f, 1f) * 100).toInt()}%"

fun nowTime(millis: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))

fun nowHm(millis: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

fun nowDate(millis: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(millis))

/** Day of a Steam build, in the UI language: "27/03/2026" / "Mar 27, 2026". */
fun formatBuildDate(epochSeconds: Long): String {
    val pt = AppText.language == AppLanguage.PT_BR
    return SimpleDateFormat(if (pt) "dd/MM/yyyy" else "MMM d, yyyy", if (pt) ptBr else enUs).format(Date(epochSeconds * 1000L))
}

/** "hoje 20:43" / "16/12/2026 20:43" for Status. */
fun formatWhen(millis: Long, now: Long = System.currentTimeMillis()): String {
    val sameDay = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(millis)) ==
        SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(now))
    return if (sameDay) "${tr("today", "hoje")} ${nowHm(millis)}" else "${nowDate(millis)} ${nowHm(millis)}"
}

/** Builds the diagnostic text copied by Status (API key is never included). */
fun sanitizeLogLine(message: String, apiKey: String): String {
    if (apiKey.isBlank()) return message
    return message.replace(apiKey, "***")
}

@Suppress("unused")
fun String.hashIndex(mod: Int): Int = if (mod <= 0) 0 else abs(hashCode()) % mod
