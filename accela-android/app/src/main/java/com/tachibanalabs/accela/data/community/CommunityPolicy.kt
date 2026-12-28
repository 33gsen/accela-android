package com.tachibanalabs.accela.data.community

import com.tachibanalabs.accela.data.runner.InstalledApps
import com.tachibanalabs.accela.data.runner.RunnerDetector
import com.tachibanalabs.accela.data.runner.RunnerKind
import java.util.Locale

/** Which of a maker's same-named variants this device is (pure, JVM-tested). */
object DevicePolicy {
    /** `Build.SOC_MODEL` → EmuReady's chip name, for chips used by devices that share a model name. */
    private val SOC_NAMES = mapOf(
        "SM8550" to "Snapdragon 8 Gen 2",
        "QCS8550" to "Snapdragon 8 Gen 2",
        "SM8250" to "Snapdragon 865",
    )

    /** The Snapdragon 8 Gen 2 Thors differ only in memory: Base 8 GB, Pro 12 GB, Max 16 GB. */
    private val THOR_BY_RAM = mapOf(8 to "Thor Base", 12 to "Thor Pro", 16 to "Thor Max")
    private const val THOR_SOC = "Snapdragon 8 Gen 2"

    /**
     * [candidates] is EmuReady's answer for the model name. An uncertain answer is narrowed by what
     * the device knows about itself; whatever stays ambiguous stays a list.
     */
    fun resolve(candidates: List<DeviceCandidate>, certain: Boolean, identity: DeviceIdentity): CommunityDevice {
        if (certain) return CommunityDevice(candidates.take(1))
        // EmuReady may also answer an uncertain match with a single guess: that is not "this device".
        val soc = SOC_NAMES[identity.socCode?.trim()?.uppercase(Locale.ROOT)]
        val possible = if (soc == null) candidates else candidates.filter { it.soc == soc }
        if (!isThor(identity)) return CommunityDevice(possible.takeIf { it.size > 1 }.orEmpty())
        if (possible.isNotEmpty() && possible.all { it.soc == THOR_SOC }) {
            val name = identity.ramBytes?.let(::ramTierGb)?.let(THOR_BY_RAM::get)
            possible.singleOrNull { it.model == name }?.let { return CommunityDevice(listOf(it), byMemory = true) }
        }
        return CommunityDevice(possible)
    }

    private fun isThor(identity: DeviceIdentity): Boolean =
        identity.manufacturer.trim().equals("AYN", ignoreCase = true) && identity.model.contains("thor", ignoreCase = true)

    /** Marketed size for the memory Android reports (always a little less); null outside the known tiers. */
    internal fun ramTierGb(bytes: Long): Int? {
        val gib = bytes.toDouble() / (1L shl 30)
        return when {
            gib > 6.4 && gib <= 8.1 -> 8
            gib > 10.4 && gib <= 12.1 -> 12
            gib > 14.2 && gib <= 16.1 -> 16
            else -> null
        }
    }
}

/** Apps that run Windows games, by the names EmuReady uses. None is ever required. */
object RunnerCatalog {
    data class Entry(val packageName: String, val runner: String)

    /** Runners ACCELA recognises to filter reports, but does not open games in. */
    val others: List<Entry> = listOf(
        Entry("com.winlator", "Winlator"),
        Entry("com.winlator.cmod", "Winlator"),
        Entry("com.micewine.emu", "MiceWine"),
        Entry("com.eltechs.ed", "ExaGear"),
        Entry("com.OxGames.Pluvia", "Pluvia"),
    )

    /** GameHub Lite and BannerHub count as GameHub: EmuReady files them together. */
    fun installed(apps: InstalledApps): Set<String> =
        RunnerDetector.detect(apps).mapTo(LinkedHashSet()) { it.kind.community } +
            others.filter { apps.label(it.packageName) != null }.map { it.runner }

    /** Whether a report for [runner] comes with a configuration ACCELA can open the game with. */
    fun canApplyConfig(runner: String): Boolean = RunnerKind.entries.any { it.community == runner && it.canApplyConfig }
}

/** Which runner's reports to show. */
sealed interface RunnerChoice {
    /** Nothing chosen yet: the runner installed here, when the game has reports for it. */
    data object Auto : RunnerChoice
    data object All : RunnerChoice
    data class Only(val runner: String) : RunnerChoice
}

data class RunnerOption(val runner: String, val count: Int)

/** Order and filter of reports (pure, JVM-tested). */
object ReportPolicy {
    enum class Closeness { SAME_DEVICE, SAME_CHIP, OTHER }

    fun closeness(report: CommunityReport, device: CommunityDevice?): Closeness = when {
        device == null -> Closeness.OTHER
        device.isCandidate(report.deviceId) -> Closeness.SAME_DEVICE
        device.soc != null && report.soc == device.soc -> Closeness.SAME_CHIP
        else -> Closeness.OTHER
    }

    /** Runners present in the reports, installed ones first, then by number of reports. */
    fun options(reports: List<CommunityReport>, installed: Set<String>): List<RunnerOption> =
        reports.groupingBy { it.runner }.eachCount()
            .map { RunnerOption(it.key, it.value) }
            .sortedWith(compareByDescending<RunnerOption> { it.runner in installed }.thenByDescending { it.count }.thenBy { it.runner })

    /**
     * The runner to filter by, or null for all. A choice carries over to other games, but a game
     * without reports for it shows everything instead of an empty list.
     */
    fun selected(choice: RunnerChoice, options: List<RunnerOption>, installed: Set<String>): String? = when (choice) {
        RunnerChoice.All -> null
        is RunnerChoice.Only -> choice.runner.takeIf { r -> options.any { it.runner == r } }
        // Several installed runners: all reports, with theirs first in each group (see [visible]).
        RunnerChoice.Auto -> options.filter { it.runner in installed }.singleOrNull()?.runner
    }

    /** Same device, then same chip, then the rest; inside each: installed runners, newest, most helpful. */
    fun visible(
        reports: List<CommunityReport>,
        runner: String?,
        device: CommunityDevice?,
        installed: Set<String>,
    ): List<CommunityReport> = reports
        .filter { runner == null || it.runner == runner }
        .sortedWith(
            compareBy<CommunityReport> { closeness(it, device) }
                .thenByDescending { it.runner in installed }
                .thenByDescending { it.createdAtMs ?: Long.MIN_VALUE }
                .thenByDescending { it.upVotes - it.downVotes },
        )

    /** One list from both endpoints: chip and settings come from one, dates from the other. */
    fun merge(known: List<CommunityReport>, more: List<CommunityReport>): List<CommunityReport> {
        val byId = LinkedHashMap<String, CommunityReport>()
        (known + more).forEach { r ->
            val old = byId[r.id]
            byId[r.id] = if (old == null) r else old.copy(
                brand = old.brand ?: r.brand,
                deviceId = old.deviceId ?: r.deviceId,
                soc = old.soc ?: r.soc,
                createdAtMs = old.createdAtMs ?: r.createdAtMs,
                fields = old.fields.ifEmpty { r.fields },
            )
        }
        return byId.values.toList()
    }
}
