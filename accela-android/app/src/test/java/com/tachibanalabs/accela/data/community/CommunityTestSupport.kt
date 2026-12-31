package com.tachibanalabs.accela.data.community

import java.util.Collections

/** Trimmed copies of real EmuReady answers (Hollow Knight, 2026-12-27). */
internal fun fixture(name: String): String =
    checkNotNull(CommunityException::class.java.classLoader?.getResource("emuready/$name.json")) { "missing fixture $name" }.readText()

internal const val GAME_ID = "fdcea87b-192e-4a03-a502-9b97c684a8fa"
internal const val S25_ID = "66d3a75d-c157-40c3-b1fe-65a87e20500c"

internal val S25 = DeviceIdentity("samsung", "SM-S936B", "SM8750", 11_500_000_000L)
internal val S25_DEVICE = DeviceCandidate(S25_ID, "Galaxy S25+ (SD)", "Samsung", "Snapdragon 8 Elite")

internal fun report(
    id: String,
    runner: String = "GameNative",
    deviceId: String? = null,
    soc: String? = null,
    rank: Int? = 2,
    votes: Int = 0,
    at: Long? = null,
    fields: Map<String, String> = emptyMap(),
    device: String = "Device $id",
) = CommunityReport(
    id = id, device = device, deviceId = deviceId, soc = soc, runner = runner, rank = rank, upVotes = votes, createdAtMs = at,
    fields = fields.map { CommunityField(it.key, it.key, it.value) },
)

/** Records what is asked and answers from its properties; a property that throws is a failure. */
internal class FakeApi : CommunityApi {
    val calls: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())

    var onRecognize: suspend () -> Pair<Boolean, List<DeviceCandidate>> = { true to listOf(S25_DEVICE) }
    var onLookup: suspend (String) -> GameLookup = { id ->
        GameLookup(CommunityGame(id, "g$id", total = 2, reports = listOf(report("a", soc = "Snapdragon 8 Elite"), report("b"))), mapOf("Snapdragon 8 Elite" to "soc-elite"))
    }
    var onVerdict: suspend () -> CommunityVerdict? = { CommunityVerdict(VerdictScope.DEVICE, 2, 1) }
    var onRatings: suspend (List<String>) -> Map<String, CommunityVerdict> = { ids -> ids.associateWith { CommunityVerdict(VerdictScope.DEVICE, 1, 1) } }
    var onReports: suspend (String?) -> ReportsPage = { ReportsPage(listOf(report("a", at = 5L), report("c", at = 4L)), null) }
    var onConfig: suspend () -> String = { "{}" }

    override suspend fun recognize(manufacturer: String, model: String) = onRecognize().also { calls += "recognize $manufacturer/$model" }
    override suspend fun lookup(steamAppId: String): GameLookup {
        calls += "lookup $steamAppId"
        return onLookup(steamAppId)
    }
    override suspend fun verdict(gameId: String, deviceId: String?, socId: String?): CommunityVerdict? {
        calls += "verdict device=$deviceId soc=$socId"
        return onVerdict()
    }
    override suspend fun ratings(steamAppIds: List<String>, deviceId: String?, soc: String?): Map<String, CommunityVerdict> {
        calls += "ratings ${steamAppIds.size} device=$deviceId soc=$soc"
        return onRatings(steamAppIds)
    }
    override suspend fun reports(gameId: String, cursor: String?): ReportsPage {
        calls += "reports $cursor"
        return onReports(cursor)
    }
    override suspend fun gameNativeConfig(reportId: String): String {
        calls += "config $reportId"
        return onConfig()
    }

    fun count(prefix: String) = synchronized(calls) { calls.count { it.startsWith(prefix) } }
}

internal fun offline(): Nothing = throw CommunityException(CommunityFailure.OFFLINE, "offline")
