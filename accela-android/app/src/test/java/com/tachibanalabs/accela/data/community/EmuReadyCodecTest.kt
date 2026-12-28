package com.tachibanalabs.accela.data.community

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The wire format, against trimmed copies of real answers. */
class EmuReadyCodecTest {
    private fun payload(name: String) = EmuReadyCodec.unwrap(fixture(name))

    @Test
    fun `requests are wrapped the SuperJSON way`() {
        assertEquals("""{"json":{"limit":5}}""", EmuReadyCodec.wrap(buildJsonObject { put("limit", 5) }))
    }

    @Test
    fun `lookup reads device, chip, runner, rating and settings`() {
        val lookup = EmuReadyCodec.lookup(payload("lookup"), "367520")
        val game = lookup.game
        assertEquals(GAME_ID, game.gameId)
        assertEquals("the real total, not the page size", 56, game.total)
        assertEquals(5, game.reports.size)

        val s25 = game.reports.first { it.deviceId == S25_ID }
        assertEquals("Galaxy S25+ (SD)", s25.device)
        assertEquals("Snapdragon 8 Elite", s25.soc)
        assertEquals("GameNative", s25.runner)
        assertEquals(2, s25.rank)
        assertEquals("Great", s25.label)
        assertNull("the lookup has no dates", s25.createdAtMs)
        assertEquals("1.10.3", s25.fields.first { it.name == "dxvk_version" }.value)
        assertFalse("empty settings are dropped", s25.fields.any { it.name == "average_fps" })

        assertEquals("37f1a02f-870b-4988-a8b9-b9bc45aab509", lookup.socIds["Snapdragon 8 Gen 2"])
        assertEquals("null notes are just empty", "", game.reports.first { it.device.contains("Ultra") }.notes)
    }

    @Test
    fun `a game EmuReady does not know has no reports`() {
        val body = """{"result":{"data":{"json":{"success":true,"results":[{"steamAppId":"5","game":null,"matchStrategy":"not_found"}]}}}}"""
        assertEquals(CommunityGame("5"), EmuReadyCodec.lookup(EmuReadyCodec.unwrap(body), "5").game)
        // An answer about some other game is not an answer.
        assertEquals(CommunityGame("6"), EmuReadyCodec.lookup(EmuReadyCodec.unwrap(body), "6").game)
    }

    @Test
    fun `the paged list has dates, brands and a cursor`() {
        val page = EmuReadyCodec.page(payload("page"))
        assertEquals(3, page.reports.size)
        assertEquals("2026-03-22T16:12:06.675Z_1269445e-b0ab-40bd-8a7a-030c159af3bf", page.nextCursor)
        val first = page.reports.first()
        assertEquals("Samsung", first.brand)
        assertEquals(1, first.upVotes)
        assertEquals(Instant.parse("2026-08-31T21:11:32.717Z").toEpochMilli(), first.createdAtMs)
    }

    @Test
    fun `verdict carries whose experience it is`() {
        val verdict = EmuReadyCodec.verdict(payload("verdict"), GAME_ID)
        assertEquals(CommunityVerdict(VerdictScope.DEVICE, 2, 1, Instant.parse("2025-09-19T22:10:00.658Z").toEpochMilli(), "GameNative"), verdict)
        assertNull(EmuReadyCodec.verdict(payload("verdict"), "another-game"))
    }

    @Test
    fun `an unknown scope is not presented as something else`() {
        val body = """{"result":{"data":{"json":{"verdicts":[{"gameId":"g","scope":"planet","rank":1,"reportCount":3}]}}}}"""
        assertNull(EmuReadyCodec.verdict(EmuReadyCodec.unwrap(body), "g"))
    }

    @Test
    fun `configuration is the document inside the answer`() {
        assertTrue(EmuReadyCodec.config(payload("config")).startsWith("{"))
    }

    @Test
    fun `devices keep every candidate`() {
        assertEquals(listOf(S25_DEVICE), EmuReadyCodec.devices(payload("device-s25")))
        assertEquals(listOf("Thor Max", "Thor Pro", "Thor Base"), EmuReadyCodec.devices(payload("device-thor")).map { it.model })
    }

    @Test
    fun `broken entries are skipped, the rest is kept`() {
        val body = """{"result":{"data":{"json":{"items":[{"id":"x"},7,{"id":"ok","device":{"modelName":"D"},"emulator":{"name":"R"},"performance":null,"createdAt":"yesterday"}],"nextCursor":null}}}}"""
        val page = EmuReadyCodec.page(EmuReadyCodec.unwrap(body))
        assertEquals(listOf("ok"), page.reports.map { it.id })
        assertNull(page.reports.single().rank)
        assertNull(page.reports.single().createdAtMs)
        assertNull(page.nextCursor)
    }

    @Test
    fun `error envelopes and garbage are failures, never empty data`() {
        val error = assertThrows(CommunityException::class.java) {
            EmuReadyCodec.unwrap("""{"error":{"json":{"message":"Unsupported emulator type","code":-32600}}}""")
        }
        assertEquals("Unsupported emulator type", error.message)
        for (body in listOf("", "<html>", "[]", "{}", """{"result":{}}""")) {
            assertThrows(body, CommunityException::class.java) { EmuReadyCodec.unwrap(body) }
        }
        assertThrows(CommunityException::class.java) { EmuReadyCodec.lookup(EmuReadyCodec.unwrap("""{"result":{"data":{"json":{}}}}"""), "1") }
        assertThrows(CommunityException::class.java) { EmuReadyCodec.page(EmuReadyCodec.unwrap("""{"result":{"data":{"json":{}}}}""")) }
    }
}
