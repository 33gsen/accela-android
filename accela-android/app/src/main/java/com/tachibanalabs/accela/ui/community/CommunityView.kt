package com.tachibanalabs.accela.ui.community

import com.tachibanalabs.accela.data.community.CommunityDevice
import com.tachibanalabs.accela.data.community.CommunityFailure
import com.tachibanalabs.accela.data.community.CommunityReport
import com.tachibanalabs.accela.data.community.CommunityVerdict
import com.tachibanalabs.accela.data.community.EmuReadyApi
import com.tachibanalabs.accela.data.community.ReportPolicy
import com.tachibanalabs.accela.data.community.RunnerOption
import com.tachibanalabs.accela.data.community.VerdictScope
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.CommunityFocus
import com.tachibanalabs.accela.ui.state.formatBuildDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * Community data in words (pure, JVM-tested). Two rules: say whose experience it is (this device,
 * this chip, other devices) next to every verdict, and never turn a rating into a number.
 */

/** What the community block shows. */
internal enum class CommunityPhase { LOADING, EMPTY, UNAVAILABLE, DATA }

internal fun phaseOf(focus: CommunityFocus): CommunityPhase {
    val game = focus.state.game
    return when {
        game != null && game.total > 0 -> CommunityPhase.DATA
        // An old "no reports" stands until something newer arrives.
        game != null -> CommunityPhase.EMPTY
        focus.state.failure != null && !focus.state.loading -> CommunityPhase.UNAVAILABLE
        else -> CommunityPhase.LOADING
    }
}

/** Filter options, the active one (null = all) and the reports it leaves, in display order. */
internal data class CommunityListing(val options: List<RunnerOption>, val runner: String?, val reports: List<CommunityReport>)

internal fun listingOf(focus: CommunityFocus): CommunityListing {
    val all = focus.state.game?.reports.orEmpty()
    val options = ReportPolicy.options(all, focus.installed)
    val runner = ReportPolicy.selected(focus.runner, options, focus.installed)
    return CommunityListing(options, runner, ReportPolicy.visible(all, runner, focus.device, focus.installed))
}

// ---------------------------------------------------------------------------------------------
// Ratings
// ---------------------------------------------------------------------------------------------

internal enum class RankTone { GOOD, FAIR, POOR, BAD, UNKNOWN }

internal fun rankTone(rank: Int?): RankTone = when (rank) {
    1, 2 -> RankTone.GOOD
    3 -> RankTone.FAIR
    4, 5 -> RankTone.POOR
    6, 7, 8 -> RankTone.BAD
    else -> RankTone.UNKNOWN
}

/** EmuReady's scale in the UI language; its own word for ratings added later. */
internal fun rankLabel(rank: Int?, label: String): String = when (rank) {
    1 -> tr("Perfect", "Perfeito")
    2 -> tr("Great", "Ótimo")
    3 -> tr("Playable", "Jogável")
    4 -> tr("Very slow", "Muito lento")
    5 -> tr("Major issues", "Problemas sérios")
    6 -> tr("Intro only", "Só a abertura")
    7 -> tr("Only loads", "Só carrega")
    8 -> tr("Doesn't run", "Não roda")
    else -> label.ifBlank { tr("Not rated", "Sem nota") }
}

/** The verdict as a short sentence ("Runs great"). */
internal fun rankSentence(rank: Int): String = when (rank) {
    1 -> tr("Runs perfectly", "Roda perfeitamente")
    2 -> tr("Runs great", "Roda muito bem")
    3 -> tr("Playable", "Jogável")
    4 -> tr("Runs very slowly", "Roda muito devagar")
    5 -> tr("Runs with major issues", "Roda com problemas sérios")
    6 -> tr("Stops at the intro", "Para na abertura")
    7 -> tr("Only loads", "Só carrega")
    8 -> tr("Doesn't run", "Não roda")
    else -> tr("Mixed results", "Resultados variados")
}

// ---------------------------------------------------------------------------------------------
// Devices
// ---------------------------------------------------------------------------------------------

/** "Galaxy S25+ (SD)" → "Galaxy S25+"; bare numbers get their brand back ("OnePlus 13R"). */
internal fun deviceName(model: String, brand: String?): String {
    val name = model.replace(Regex("""\s*(\((SD|Exynos)\)|- SD)$"""), "").trim().ifEmpty { model }
    val bare = name.first().isDigit() || name.length <= 3
    return if (bare && !brand.isNullOrBlank()) "$brand $name" else name
}

/** Name for this device, only when it is known which one it is. */
internal fun ownDeviceName(device: CommunityDevice?): String? = device?.exact?.let { deviceName(it.model, it.brand) }

/** One line about how this device was matched, for the full page. */
internal fun deviceLine(device: CommunityDevice?): String? = when {
    device == null -> null
    device.exact != null && device.byMemory -> tr(
        "Your device: ${ownDeviceName(device)}, recognized by its memory",
        "Seu aparelho: ${ownDeviceName(device)}, reconhecido pela memória",
    )
    device.exact != null -> tr("Your device: ${ownDeviceName(device)}", "Seu aparelho: ${ownDeviceName(device)}")
    device.candidates.isEmpty() -> tr("EmuReady doesn't list your device yet", "O EmuReady ainda não lista o seu aparelho")
    else -> {
        val names = device.candidates.joinToString(" / ") { it.model }
        tr("Your device: one of $names", "Seu aparelho: um destes, $names")
    }
}

// ---------------------------------------------------------------------------------------------
// Verdict
// ---------------------------------------------------------------------------------------------

internal fun reportCount(n: Int): String = if (n == 1) tr("1 report", "1 relato") else tr("$n reports", "$n relatos")

/** "Runs great on your Galaxy S25+" / "… on Snapdragon 8 Gen 2" / "… on other devices". */
internal fun verdictTitle(verdict: CommunityVerdict, device: CommunityDevice?): String {
    val how = rankSentence(verdict.rank)
    val own = ownDeviceName(device)
    return when (verdict.scope) {
        VerdictScope.DEVICE -> if (own != null) tr("$how on your $own", "$how no seu $own") else how
        VerdictScope.SOC -> device?.soc?.let { tr("$how on $it", "$how com $it") } ?: how
        VerdictScope.ALL -> if (device?.candidates.isNullOrEmpty()) {
            tr("$how for the community", "$how para a comunidade")
        } else {
            tr("$how on other devices", "$how em outros aparelhos")
        }
    }
}

/** Sample size first: one report is one person. */
internal fun verdictDetail(verdict: CommunityVerdict): String = listOfNotNull(
    reportCount(verdict.reportCount),
    verdict.bestRunner?.let { if (verdict.reportCount == 1) tr("with $it", "com $it") else tr("best with $it", "melhor com $it") },
    verdict.latestAtMs?.let { at ->
        val date = formatBuildDate(at / 1000L)
        if (verdict.reportCount == 1) date else tr("latest $date", "último em $date")
    },
).joinToString(" · ")

/** Why the verdict is not about this very device, when that needs saying. */
internal fun scopeNote(verdict: CommunityVerdict, device: CommunityDevice?): String? {
    val own = ownDeviceName(device) ?: return null
    return if (verdict.scope == VerdictScope.DEVICE) null else tr("Nobody reported it on $own yet.", "Ninguém relatou no $own ainda.")
}

/** Shown under data that could not be refreshed. */
internal fun staleNote(focus: CommunityFocus): String? {
    val at = focus.state.fetchedAtMs ?: return null
    if (focus.state.failure == null || focus.state.game == null) return null
    val date = formatBuildDate(at / 1000L)
    return tr("Couldn't refresh. Saved on $date.", "Não deu para atualizar. Salvo em $date.")
}

internal fun failureText(failure: CommunityFailure?): String = when (failure) {
    CommunityFailure.OFFLINE -> tr("Couldn't reach the community right now.", "Não deu para falar com a comunidade agora.")
    CommunityFailure.LIMITED -> tr("EmuReady is busy. Try again in a few minutes.", "O EmuReady está ocupado. Tente em alguns minutos.")
    else -> tr("Community data is unavailable right now.", "Dados da comunidade indisponíveis agora.")
}

/** "56 reports" / "50 reports loaded": how many more are about PC is only known once they arrive. */
internal fun listCaption(focus: CommunityFocus): String {
    val n = focus.state.game?.reports?.size ?: 0
    return when {
        !focus.partial -> reportCount(n)
        n == 1 -> tr("1 report loaded", "1 relato carregado")
        else -> tr("$n reports loaded", "$n relatos carregados")
    }
}

/** The way into the page. */
internal fun openListLabel(focus: CommunityFocus): String {
    val n = focus.state.game?.reports?.size ?: 0
    return when {
        focus.partial -> tr("See the reports", "Ver os relatos")
        n == 1 -> tr("See the report", "Ver o relato")
        else -> tr("See all $n reports", "Ver os $n relatos")
    }
}

/** Nothing to show, and what exactly is known about it. */
internal fun emptyText(focus: CommunityFocus): String = when {
    focus.partial -> tr("No PC reports among the ones loaded so far.", "Nenhum relato de PC entre os carregados até agora.")
    focus.otherPlatforms -> tr("Nobody has reported the PC version yet.", "Ninguém relatou a versão de PC ainda.")
    else -> tr("No community reports yet.", "Sem relatos da comunidade ainda.")
}

// ---------------------------------------------------------------------------------------------
// Reports
// ---------------------------------------------------------------------------------------------

private val NOT_SETTINGS = setOf("youtube", "media_url", "game_size", "download_size")
private val BLANKS = setOf("n/a", "na", "none", "-", "null")

/** "[StevenMXZ] Turnip v26.0.0|||file.zip" → "[StevenMXZ] Turnip v26.0.0"; booleans → On/Off. */
private fun cleanValue(raw: String): String? {
    val value = raw.substringBefore("|||").trim()
    return when (value.lowercase()) {
        in BLANKS -> null
        "true" -> tr("On", "Ativo")
        "false" -> tr("Off", "Inativo")
        else -> value.takeIf { it.isNotEmpty() }
    }
}

/** The settings a person wrote down, minus links, sizes and blanks. */
internal fun settingRows(report: CommunityReport): List<Pair<String, String>> =
    report.fields.filter { it.name !in NOT_SETTINGS }.mapNotNull { f -> cleanValue(f.value)?.let { f.label.trim() to it } }

private fun CommunityReport.field(vararg names: String): String? =
    names.firstNotNullOfOrNull { n -> fields.firstOrNull { it.name == n }?.value?.let(::cleanValue) }

private val FPS = Regex("""^~?\s*(\d{1,3})(?:\s*(?:-|–|to)\s*(\d{1,3}))?\s*(\+)?\s*(?:fps)?$""", RegexOption.IGNORE_CASE)

/** FPS exactly as the person reported it, or null. Free text in that field is not a number. */
internal fun reportedFps(report: CommunityReport): String? {
    val m = FPS.find(report.field("average_fps")?.trim() ?: return null) ?: return null
    val (from, to, plus) = m.destructured
    if (from.toInt() == 0) return null
    return from + (if (to.isNotEmpty()) "–$to" else "") + plus + " FPS"
}

private val RESOLUTION = Regex("""(\d{3,4})\s*[x×]\s*(\d{3,4})""", RegexOption.IGNORE_CASE)

/** The two or three facts worth seeing before opening a report. */
internal fun highlights(report: CommunityReport): List<String> = listOfNotNull(
    reportedFps(report),
    report.field("resolution", "game_resolution")?.let { RESOLUTION.find(it) }?.let { "${it.groupValues[1]}×${it.groupValues[2]}" },
    report.field("dynamic_driver_version", "gpu_driver", "graphics_driver")?.takeIf { it.length in 4..30 },
)

/** "GameNative 0.9.1"; versions that are not a version ("Latest", "111") are left to the settings. */
internal fun runnerLine(report: CommunityReport): String {
    val version = report.field("emulator_version")?.trim()?.trimEnd('.')?.removePrefix("v")?.removePrefix("V")
    return if (version != null && Regex("""\d+(\.\d+){1,3}""").matches(version)) "${report.runner} $version" else report.runner
}

/** "Galaxy S25+ · Snapdragon 8 Elite". */
internal fun reportDeviceLine(report: CommunityReport): String =
    listOfNotNull(deviceName(report.device, report.brand), report.soc).joinToString(" · ")

/** Badge for reports close to this device; null for the others. */
internal fun closenessLabel(report: CommunityReport, device: CommunityDevice?): String? =
    when (ReportPolicy.closeness(report, device)) {
        ReportPolicy.Closeness.SAME_DEVICE -> if (device?.exact != null) tr("Your device", "Seu aparelho") else tr("Same family", "Mesma família")
        ReportPolicy.Closeness.SAME_CHIP -> tr("Same chip", "Mesmo chip")
        ReportPolicy.Closeness.OTHER -> null
    }

/** The reported settings as text for the clipboard, with where they came from. */
internal fun settingsForClipboard(game: String, report: CommunityReport, rows: List<Pair<String, String>>): String = buildString {
    appendLine("$game · ${runnerLine(report)} · ${reportDeviceLine(report)}")
    rows.forEach { (label, value) -> appendLine("$label: $value") }
    append("EmuReady: ${EmuReadyApi.reportUrl(report.id)}")
}

private val pretty = Json { prettyPrint = true }

/** The configuration, indented; text that is not JSON is shown as it came. */
internal fun prettyConfig(raw: String): String = runCatching {
    val parsed = Json.parseToJsonElement(raw)
    if (parsed is JsonObject) pretty.encodeToString(JsonObject.serializer(), parsed) else raw
}.getOrDefault(raw)

