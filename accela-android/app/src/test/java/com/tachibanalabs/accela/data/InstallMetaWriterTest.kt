package com.tachibanalabs.accela.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstallMetaWriterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject
    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.depots() = getValue("depots").jsonArray.map { it.jsonObject }

    private val existing = obj(
        """{"appid":"10","name":"My Game","buildid":"100","depots":[{"id":"11","size":100,"manifestId":"a"},{"id":"12","size":50,"manifestId":"c"}],
           "goldberg":true,"steamless":true,"size":150,"installed_at":"2026-01-01T00:00:00","source":"HUBCAP","custom":"kept"}""",
    )
    private val done = obj(
        """{"appid":"10","game_name":"Game","buildid":"200","final_bytes":120,"goldberg_applied":true,"steamless_applied":false,
           "depots":[{"id":"11","size":120,"manifest":"b","desc":"Content"}]}""",
    )
    private val update = InstallRecord("10", "Game", "HUBCAP", "z.zip", listOf("11", "12", "13"), isUpdate = true, toBuild = "200")

    @Test
    fun updateKeepsUntouchedDepotsAndHistory() {
        val meta = InstallMetaWriter.build(done, update, existing, "2026-12-27T00:00:00")
        assertEquals(listOf("11" to "b", "12" to "c"), meta.depots().map { it.str("id") to it.str("manifestId") })
        assertEquals("200", meta.str("buildid"))
        assertEquals("170", meta.str("size"))
        assertEquals("My Game", meta.str("name"))
        assertEquals("2026-01-01T00:00:00", meta.str("installed_at"))
        assertEquals("2026-12-27T00:00:00", meta.str("updated_at"))
        assertEquals("true", meta.str("steamless"))
        assertEquals("kept", meta.str("custom"))
        assertEquals(listOf("11", "12", "13"), meta.getValue("available_depots").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun freshInstallIgnoresAnOldMeta() {
        val meta = InstallMetaWriter.build(done, update.copy(isUpdate = false), existing, "now")
        assertEquals(listOf("11"), meta.depots().map { it.str("id") })
        assertEquals("120", meta.str("size"))
        assertEquals("now", meta.str("installed_at"))
        assertNull(meta["custom"])
    }

    @Test
    fun aResumedDownloadKeepsTheSizeOfTheGame() {
        // The second run of a 1000-byte game only had 700 left to get, or nothing at all.
        for (thisRun in listOf(700, 0)) {
            val resumed = obj("""{"appid":"10","final_bytes":$thisRun,"total_downloaded_bytes":$thisRun,"total_size_bytes":1000,"depots":[{"id":"11","size":1000,"manifest":"b"}]}""")
            assertEquals("1000", InstallMetaWriter.build(resumed, update.copy(isUpdate = false), null, "now").str("size"))
        }
        val unsized = obj("""{"appid":"10","final_bytes":700,"total_size_bytes":1000,"depots":[{"id":"11","manifest":"b"}]}""")
        assertEquals("1000", InstallMetaWriter.build(unsized, update.copy(isUpdate = false), null, "now").str("size"))
    }

    @Test
    fun writeRoundTripsThroughTheLibraryScanner() {
        val dir = tmp.newFolder("Game")
        File(dir, ".accela").mkdirs()
        File(dir, ".accela/meta.json").writeText(existing.toString())
        InstallMetaWriter.write(dir, done, update, "2026-12-27T00:00:00")
        val meta = GameLibraryScanner.readMeta(dir)!!
        assertEquals("200", meta.buildId)
        assertEquals(listOf("11", "12", "13"), meta.availableDepots)
        assertFalse(File(dir, ".accela/meta.json.tmp").exists())

        // The game stops being outdated without a rescan.
        val refreshed = InstalledGame(dir.path, "Game", "10", buildId = "100", depots = listOf(InstalledDepot("11", "a"))).withMeta(meta)
        val steam = SteamAppInfo("10", buildId = "200", depots = listOf(SteamDepot("11", os = listOf("windows"), manifest = SteamManifest("b"))))
        assertEquals(UpdateState.UpToDate, GameUpdatePolicy.version(refreshed, CachedSteamApp(1L, steam)).state)
    }
}
