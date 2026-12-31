package com.tachibanalabs.accela.data.community

import kotlinx.serialization.Serializable

/*
 * Community compatibility data (EmuReady, https://www.emuready.com), read-only.
 *
 * Everything here was written by people about their own devices: ratings, notes and settings are
 * shown as they were reported and nothing is estimated. These classes are also the disk-cache
 * format, so a new field needs a default value.
 */

/** One setting of a report ("DXVK Version" → "2.6.1-gplasync"). */
@Serializable
data class CommunityField(val name: String, val label: String, val value: String)

/** One person's report: a game on a device with a runner. */
@Serializable
data class CommunityReport(
    val id: String,
    val device: String,
    /** Only the paged list publishes the brand ("14" alone says little: Xiaomi 14). */
    val brand: String? = null,
    val deviceId: String? = null,
    /** Chip name; only the lookup by AppID publishes it. */
    val soc: String? = null,
    val runner: String,
    /** 1 (perfect) … 8 (nothing). */
    val rank: Int? = null,
    /** EmuReady's own word for [rank]. */
    val label: String = "",
    val notes: String = "",
    val upVotes: Int = 0,
    val downVotes: Int = 0,
    /** Only the paged list publishes the date. */
    val createdAtMs: Long? = null,
    val fields: List<CommunityField> = emptyList(),
)

/** How close to this device the reports behind a verdict are. */
@Serializable
enum class VerdictScope { DEVICE, SOC, ALL }

@Serializable
data class CommunityVerdict(
    val scope: VerdictScope,
    val rank: Int,
    val reportCount: Int,
    val latestAtMs: Long? = null,
    val bestRunner: String? = null,
)

/** [CommunityVerdict] in short, for a game in a list. [rank] null = nobody reported it. */
@Serializable
data class GameRating(val rank: Int? = null, val scope: VerdictScope? = null, val fetchedAtMs: Long = 0L)

/**
 * What the community says about one Steam game. [gameId] null = EmuReady does not list it.
 * As EmuReady answers it, every platform included: screens read it through [PcReports].
 */
@Serializable
data class CommunityGame(
    val steamAppId: String,
    val gameId: String? = null,
    val total: Int = 0,
    val reports: List<CommunityReport> = emptyList(),
    val verdict: CommunityVerdict? = null,
    /** Next page of [reports]; null when everything is loaded. */
    val nextCursor: String? = null,
    /** Which device the verdict was asked for ([CommunityDevice.verdictKey]). */
    val verdictKey: String? = null,
    /** False when the verdict or the dates could not be loaded: worth another try soon. */
    val complete: Boolean = true,
)

@Serializable
data class DeviceCandidate(
    val id: String,
    val model: String,
    val brand: String = "",
    val soc: String? = null,
)

/**
 * This device in EmuReady's catalogue. One [candidates] entry = known; several = the maker reuses
 * the same model name (AYN Thor) and nothing on the device settles it; none = not listed.
 */
@Serializable
data class CommunityDevice(
    val candidates: List<DeviceCandidate> = emptyList(),
    /** Picked among same-named variants by this device's memory, not named by the system. */
    val byMemory: Boolean = false,
) {
    val exact: DeviceCandidate? get() = candidates.singleOrNull()

    /** The chip, when every candidate has the same one. */
    val soc: String? get() = candidates.mapNotNull { it.soc }.distinct().singleOrNull()?.takeIf { candidates.all { c -> c.soc == it } }

    fun isCandidate(deviceId: String?): Boolean = deviceId != null && candidates.any { it.id == deviceId }

    /** A cached verdict is only valid for the device it was asked for. */
    val verdictKey: String get() = exact?.let { "device:${it.id}" } ?: soc?.let { "soc:$it" } ?: "all"
}

/** What the system says about this device. Only [manufacturer] and [model] ever leave it. */
data class DeviceIdentity(
    val manufacturer: String,
    val model: String,
    /** `Build.SOC_MODEL` (Android 12+), e.g. "SM8550". Compared locally, never sent. */
    val socCode: String? = null,
    /** Physical memory. Compared locally, never sent. */
    val ramBytes: Long? = null,
)

enum class CommunityFailure { OFFLINE, LIMITED, UNAVAILABLE }

class CommunityException(
    val failure: CommunityFailure,
    message: String,
    /** How long the service asked us to wait (429). */
    val retryAfterMs: Long? = null,
    /** The request itself was refused (HTTP 400): asking again changes nothing. */
    val rejected: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)
