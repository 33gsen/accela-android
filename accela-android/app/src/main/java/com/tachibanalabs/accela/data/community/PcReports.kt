package com.tachibanalabs.accela.data.community

/**
 * EmuReady covers every platform and ACCELA only PC games. This is the one place that says which
 * reports count: anything filed under a runner that isn't on the list below is about a console
 * version of the game, whatever its rating.
 */
object PcRunners {
    /** Letters only, so "Winlator CMod", "GameHub Lite" and "winlator-cmod" find their family. */
    private val FAMILIES = listOf("gamenative", "gamehub", "bannerhub", "droiddeck", "winlator", "micewine", "exagear", "pluvia", "mobox")

    /** An allowlist: a new console emulator stays out by itself. */
    fun isPc(runner: String): Boolean {
        val name = runner.lowercase().filter { it in 'a'..'z' }
        return FAMILIES.any(name::startsWith)
    }
}

/**
 * The PC side of what EmuReady answered. The answer itself is cached and paged as it came, so this
 * runs on whatever is about to be shown, old cache included (pure, JVM-tested).
 */
data class PcReports(
    /** Only PC reports. `total` counts the ones loaded: how many of the others are for PC isn't known. */
    val game: CommunityGame,
    /** EmuReady has reports that aren't loaded; some may be for PC. */
    val partial: Boolean,
    /** Some of what was loaded is about other platforms. */
    val otherPlatforms: Boolean,
) {
    companion object {
        fun of(raw: CommunityGame, device: CommunityDevice?): PcReports {
            val pc = raw.reports.filter { PcRunners.isPc(it.runner) }
            val partial = raw.nextCursor != null || raw.reports.size < raw.total
            val others = pc.size < raw.reports.size
            // EmuReady's verdict mixes every platform: it only stands when all it can be about is here and is PC.
            val verdict = if (!partial && !others) {
                raw.verdict?.let { v -> v.copy(bestRunner = v.bestRunner?.takeIf(PcRunners::isPc)) }
            } else {
                verdictOf(pc, device)
            }
            return PcReports(raw.copy(total = pc.size, reports = pc, verdict = verdict), partial, others)
        }

        /** Same steps as EmuReady's: this device, else its chip, else everyone. */
        fun verdictOf(reports: List<CommunityReport>, device: CommunityDevice?): CommunityVerdict? {
            val rated = reports.filter { it.rank != null }
            val own = device?.exact?.let { me -> rated.filter { it.deviceId == me.id } }.orEmpty()
            val chip = device?.soc?.let { soc -> rated.filter { it.soc == soc || device.isCandidate(it.deviceId) } }.orEmpty()
            return when {
                own.isNotEmpty() -> summary(VerdictScope.DEVICE, own)
                chip.isNotEmpty() -> summary(VerdictScope.SOC, chip)
                rated.isNotEmpty() -> summary(VerdictScope.ALL, rated)
                else -> null
            }
        }

        private fun summary(scope: VerdictScope, reports: List<CommunityReport>) = CommunityVerdict(
            scope = scope,
            rank = middle(reports),
            reportCount = reports.size,
            latestAtMs = reports.mapNotNull { it.createdAtMs }.maxOrNull(),
            bestRunner = reports.groupBy { it.runner }.entries
                .minWithOrNull(compareBy({ middle(it.value) }, { -it.value.size }, { it.key }))?.key,
        )

        /** The rating in the middle, always one somebody gave; between two, the worse one. */
        private fun middle(reports: List<CommunityReport>): Int = reports.mapNotNull { it.rank }.sorted().let { it[it.size / 2] }
    }
}
