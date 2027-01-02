package com.tachibanalabs.accela.data

/*
 * Update rules for installed games. Pure: compares `.accela/meta.json` with Steam's public info.
 * Manifest GIDs decide (they identify the exact files); build IDs are the fallback and the label.
 */

data class InstalledDepot(val id: String, val manifestId: String? = null, val sizeBytes: Long = 0L)

/** The part of a Library game the update check needs. */
data class InstalledGame(
    val path: String,
    val name: String,
    val appId: String? = null,
    val headerUrl: String? = null,
    val buildId: String? = null,
    val depots: List<InstalledDepot> = emptyList(),
    /** Depots the Hubcap zip offered at install time; empty for games installed before 1.6. */
    val availableDepotIds: Set<String> = emptySet(),
    val sizeBytes: Long = 0L,
    val goldberg: Boolean = false,
    val steamless: Boolean = false,
    val hasMeta: Boolean = false,
    /** Which of the game's copies this is. */
    val system: GameSystem = GameSystem.WINDOWS,
    /** Android version the copy was downloaded for ([com.tachibanalabs.accela.data.ports.PortVersion.repo]). */
    val port: String? = null,
    /** Android versions whose files were made from this folder, and the build they came from. */
    val prepared: Map<String, String> = emptyMap(),
) {
    /** Downloaded to be opened by an Android version, not by a PC game app. */
    val isForAndroid: Boolean get() = port != null || system != GameSystem.WINDOWS
}

fun GameItem.toInstalledGame(): InstalledGame = InstalledGame(
    path = path,
    name = name,
    appId = appId?.trim()?.takeIf { it.isNotEmpty() },
    headerUrl = headerUrl,
    buildId = buildId,
    depots = depots.map { InstalledDepot(it.id, it.manifestId, it.sizeBytes) },
    availableDepotIds = meta?.availableDepots.orEmpty().toSet(),
    sizeBytes = sizeBytes,
    goldberg = meta?.goldberg ?: goldbergApplied,
    steamless = steamless == true,
    hasMeta = hasMeta,
    system = meta?.system ?: GameSystem.WINDOWS,
    port = meta?.port,
    prepared = meta?.prepared.orEmpty(),
)

/** Same game after its `meta.json` changed (an update finished). */
fun InstalledGame.withMeta(meta: GameMeta): InstalledGame = copy(
    buildId = meta.buildId,
    depots = meta.depots.map { InstalledDepot(it.id, it.manifestId, it.sizeBytes) },
    availableDepotIds = meta.availableDepots.toSet(),
    hasMeta = true,
    system = meta.system,
    port = meta.port,
    prepared = meta.prepared,
)

/** Why ACCELA cannot say whether a game is up to date. */
enum class UpdateUnknown {
    /** Not looked up yet. */
    NOT_CHECKED,

    /** The folder has no Steam AppID. */
    NO_APP_ID,

    /** Not installed by ACCELA (or by a very old version): the installed build is unknown. */
    NO_BUILD,

    /** Steam publishes no build for this app. */
    NO_PUBLIC_INFO,
}

data class UpdateDepot(
    val id: String,
    val gid: String,
    val installedGid: String?,
    val sizeBytes: Long?,
    val downloadBytes: Long?,
    /** Added to the game since the install. */
    val isNew: Boolean = false,
    val isDlc: Boolean = false,
)

/** What an update would download, according to Steam. */
data class UpdatePlan(
    val appId: String,
    val fromBuild: String?,
    val toBuild: String?,
    val depots: List<UpdateDepot>,
) {
    /** Upper bound of the transfer: unchanged chunks are reused. Null when Steam omits a size. */
    val maxDownloadBytes: Long? get() = depots.map { it.downloadBytes }.sumOrNull()
    val diskBytes: Long? get() = depots.map { it.sizeBytes }.sumOrNull()

    /** DLC that came out since the install. Whether Hubcap has it is only known with its zip at hand. */
    val newDlc: List<UpdateDepot> get() = depots.filter { it.isNew && it.isDlc }

    /** The same update with only [ids]. */
    fun only(ids: Collection<String>): UpdatePlan = copy(depots = depots.filter { it.id in ids })

    private fun List<Long?>.sumOrNull(): Long? =
        if (isEmpty() || any { it == null }) null else sumOf { it ?: 0L }
}

sealed interface UpdateState {
    data class Unknown(val reason: UpdateUnknown) : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val plan: UpdatePlan) : UpdateState

    /** The last check failed and there is no earlier answer to show. */
    data object Error : UpdateState
}

/** Version facts of one installed game, ready for the UI. */
data class GameVersion(
    val state: UpdateState = UpdateState.Unknown(UpdateUnknown.NOT_CHECKED),
    val installedBuild: String? = null,
    val latestBuild: String? = null,
    val latestAtSec: Long? = null,
    val checkedAtMs: Long? = null,
) {
    val available: UpdatePlan? get() = (state as? UpdateState.Available)?.plan
}

object GameUpdatePolicy {

    /** Build IDs only grow. Null when either side is not a number. */
    fun compareBuilds(a: String?, b: String?): Int? {
        val x = a?.trim()?.toLongOrNull() ?: return null
        val y = b?.trim()?.toLongOrNull() ?: return null
        return x.compareTo(y)
    }

    /**
     * [cached] is the latest answer from Steam (null = never fetched). [checking] and [failed]
     * describe the running/last lookup; they only show when there is no answer to compare with.
     */
    fun version(
        game: InstalledGame,
        cached: CachedSteamApp?,
        checking: Boolean = false,
        failed: Boolean = false,
    ): GameVersion {
        val info = cached?.info
        val state = when {
            game.appId.isNullOrBlank() -> UpdateState.Unknown(UpdateUnknown.NO_APP_ID)
            cached == null -> when {
                checking -> UpdateState.Checking
                failed -> UpdateState.Error
                else -> UpdateState.Unknown(UpdateUnknown.NOT_CHECKED)
            }
            info == null || info.depots.none { it.manifest != null } -> UpdateState.Unknown(UpdateUnknown.NO_PUBLIC_INFO)
            else -> compare(game, info)
        }
        return GameVersion(
            state = state,
            installedBuild = game.buildId?.takeIf { it.isNotBlank() },
            latestBuild = info?.buildId,
            latestAtSec = info?.buildDateSec,
            checkedAtMs = cached?.fetchedAtMs,
        )
    }

    private fun compare(game: InstalledGame, info: SteamAppInfo): UpdateState {
        val builds = compareBuilds(game.buildId, info.buildId)
        // Newer than the (cached) Steam answer: never offer a downgrade.
        if (builds != null && builds > 0) return UpdateState.UpToDate

        val tracked = game.depots.mapNotNull { have ->
            val now = info.depot(have.id)?.manifest ?: return@mapNotNull null
            if (have.manifestId.isNullOrBlank()) null else have to now
        }
        if (tracked.isEmpty()) return compareByBuildOnly(game, info, builds)

        val changed = tracked.filter { (have, now) -> have.manifestId != now.gid }
            .map { (have, now) -> UpdateDepot(have.id, now.gid, have.manifestId, now.sizeBytes, now.downloadBytes) }
        val added = addedDepots(game, info, baseChanged = changed.isNotEmpty(), builds = builds)
        if (changed.isEmpty() && added.isEmpty()) return UpdateState.UpToDate
        return UpdateState.Available(plan(game, info, changed + added))
    }

    /** Old metadata without GIDs: only the build number can tell, so every depot is re-verified. */
    private fun compareByBuildOnly(game: InstalledGame, info: SteamAppInfo, builds: Int?): UpdateState {
        if (builds == null) return UpdateState.Unknown(if (info.buildId == null) UpdateUnknown.NO_PUBLIC_INFO else UpdateUnknown.NO_BUILD)
        if (builds == 0) return UpdateState.UpToDate
        val known = game.depots.map { it.id }.toSet()
        val target = info.depots.filter { it.id in known && it.manifest != null }
            .ifEmpty { SteamDepotSelection.baseDepots(info, game.system) }
        if (target.isEmpty()) return UpdateState.Unknown(UpdateUnknown.NO_PUBLIC_INFO)
        return UpdateState.Available(plan(game, info, target.map { it.toUpdate(isNew = false) }))
    }

    /**
     * Depots that appeared after the install, DLC included. When the depots offered at install time are
     * unknown, a missing one may be the user's own choice, so it only rides along with a real change,
     * and DLC doesn't at all. A DLC that was left out stays out, and who left all of them out is not
     * given the next one either.
     */
    private fun addedDepots(game: InstalledGame, info: SteamAppInfo, baseChanged: Boolean, builds: Int?): List<UpdateDepot> {
        val known = game.availableDepotIds
        val trigger = if (known.isEmpty()) baseChanged else baseChanged || (builds != null && builds < 0)
        if (!trigger) return emptyList()
        val installed = game.depots.map { it.id }.toSet()
        val (left, unseen) = SteamDepotSelection.gameDepots(info, game.system)
            .filter { it.id !in installed }
            .partition { it.id in known }
        val refused = left.mapNotNull { it.dlcAppId }.toSet()
        val wantsDlc = known.isNotEmpty() && (refused.isEmpty() || info.depots.any { it.isDlc && it.id in installed })
        return unseen.filter { !it.isDlc || (wantsDlc && it.dlcAppId !in refused) }.map { it.toUpdate(isNew = true) }
    }

    private fun SteamDepot.toUpdate(isNew: Boolean) = UpdateDepot(
        id = id,
        gid = manifest?.gid.orEmpty(),
        installedGid = null,
        sizeBytes = manifest?.sizeBytes,
        downloadBytes = manifest?.downloadBytes,
        isNew = isNew,
        isDlc = isDlc,
    )

    private fun plan(game: InstalledGame, info: SteamAppInfo, depots: List<UpdateDepot>) =
        UpdatePlan(appId = info.appId, fromBuild = game.buildId?.takeIf { it.isNotBlank() }, toBuild = info.buildId, depots = depots)

    /** Games with an update first, then by name; the ones ACCELA cannot check go last. */
    fun sorted(games: List<Pair<InstalledGame, GameVersion>>): List<Pair<InstalledGame, GameVersion>> =
        games.sortedWith(compareBy({ rank(it.second.state) }, { it.first.name.lowercase() }))

    private fun rank(state: UpdateState): Int = when (state) {
        is UpdateState.Available -> 0
        UpdateState.Checking, UpdateState.UpToDate -> 1
        UpdateState.Error -> 2
        is UpdateState.Unknown -> 3
    }
}

/** Outcome of comparing the Hubcap zip with what Steam publishes, before touching the game. */
sealed interface ZipCheck {
    /** The zip brings the new files; [depotIds] is exactly what the engine must download. */
    data class Ready(
        val depotIds: List<String>,
        val toBuild: String?,
        val availableDepotIds: List<String>,
        val sizeBytes: Long,
    ) : ZipCheck

    /** Hubcap has not caught up with Steam. Nothing is downloaded. */
    data class Behind(val hubcapBuild: String?, val steamBuild: String?) : ZipCheck

    /** Only new content was missing and Hubcap, already on Steam's build, doesn't have it: the game itself is current. */
    data class WithoutNew(val build: String) : ZipCheck

    /** The zip is for another app or lists no depot. */
    data object Invalid : ZipCheck
}

object UpdateZipVerifier {

    fun check(plan: UpdatePlan, zip: DepotList): ZipCheck {
        if (zip.depots.isEmpty() || (zip.appId.isNotBlank() && zip.appId != plan.appId)) return ZipCheck.Invalid
        val offered = zip.depots.filter { !it.manifestId.isNullOrBlank() }.associateBy { it.id }
        val required = plan.depots.filter { !it.isNew }
        val added = plan.depots.filter { it.isNew && it.id in offered }

        fun matchesSteam(depot: UpdateDepot) = offered[depot.id]?.manifestId == depot.gid

        // Steam may have shipped again since our answer was cached: a newer zip is fine too.
        val newerThanPlan = (GameUpdatePolicy.compareBuilds(zip.buildId, plan.toBuild) ?: 0) > 0
        val picked = when {
            required.isNotEmpty() && required.all(::matchesSteam) -> required + added.filter(::matchesSteam)
            required.isEmpty() && added.any(::matchesSteam) -> added.filter(::matchesSteam)
            newerThanPlan && required.all { it.id in offered } ->
                (required + added).filter { offered[it.id]?.manifestId != it.installedGid }
            else -> emptyList()
        }
        if (picked.isEmpty()) {
            val current = (GameUpdatePolicy.compareBuilds(zip.buildId, plan.toBuild) ?: -1) >= 0
            return if (required.isEmpty() && added.isEmpty() && current && plan.toBuild != null) ZipCheck.WithoutNew(plan.toBuild)
            else ZipCheck.Behind(zip.buildId, plan.toBuild)
        }
        return ZipCheck.Ready(
            depotIds = picked.map { it.id },
            toBuild = zip.buildId ?: plan.toBuild,
            availableDepotIds = zip.depots.map { it.id },
            sizeBytes = picked.sumOf { offered[it.id]?.sizeBytes?.takeIf { s -> s > 0L } ?: it.sizeBytes ?: 0L },
        )
    }
}

/** Free space an in-place update needs. */
object UpdateSpace {
    private const val MARGIN = 256L * 1024 * 1024
    private const val STAGING_CAP = 4L * 1024 * 1024 * 1024

    /**
     * Growth of the depots + room to rebuild changed files next to the old ones (the downloader
     * keeps the previous file until the new one is complete), capped for very large games.
     */
    fun needed(plan: UpdatePlan, installed: InstalledGame): Long {
        val have = installed.depots.associate { it.id to it.sizeBytes }
        val growth = plan.depots.sumOf { ((it.sizeBytes ?: 0L) - (have[it.id] ?: 0L)).coerceAtLeast(0L) }
        val staging = plan.depots.filter { !it.isNew }.maxOfOrNull { it.sizeBytes ?: 0L } ?: 0L
        return growth + minOf(staging, STAGING_CAP) + MARGIN
    }

    fun missing(plan: UpdatePlan, installed: InstalledGame, freeBytes: Long?): Long? {
        if (freeBytes == null || freeBytes < 0L) return null
        return (needed(plan, installed) - freeBytes).takeIf { it > 0L }
    }
}
