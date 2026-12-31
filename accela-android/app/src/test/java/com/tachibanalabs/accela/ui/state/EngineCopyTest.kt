package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.stage.PalcoLibraryFocus
import com.tachibanalabs.accela.ui.stage.PalcoPhase
import com.tachibanalabs.accela.ui.stage.PalcoProcessing
import com.tachibanalabs.accela.ui.stage.depotCountLabel
import com.tachibanalabs.accela.ui.stage.detailLine
import com.tachibanalabs.accela.ui.stage.freshDetail
import com.tachibanalabs.accela.ui.stage.librarySpecs
import com.tachibanalabs.accela.ui.stage.phaseLabel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EngineCopyTest {
    /** Names that belong to the engine and must never be read by the user. */
    private val banned = Regex(
        "goldberg|steamless|steamstub|steamkit|depot|meta\\.json|steam|\\.valve|rootfs|dotnet|\\.net\\b|proot|protobuf|pics",
        RegexOption.IGNORE_CASE,
    )

    private fun assertPlain(text: String) = assertFalse("backend name in: $text", banned.containsMatchIn(text))

    private fun inBoth(block: () -> Unit) = AppLanguage.entries.forEach {
        AppText.setLanguageForTest(it)
        block()
    }

    private fun pt(block: () -> Unit) {
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        block()
        AppText.setLanguageForTest(AppLanguage.EN)
    }

    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    // ---- Labels --------------------------------------------------------------------------------

    @Test
    fun `steps are named by what they do`() {
        assertEquals("Preparation", JobPhase.STEAMLESS.label)
        assertEquals("Compatibility", JobPhase.GOLDBERG.label)
        assertEquals("Downloading content", JobPhase.BAIXANDO.label)
        pt {
            assertEquals("Preparação", JobPhase.STEAMLESS.label)
            assertEquals("Compatibilidade", JobPhase.GOLDBERG.label)
            assertEquals("Baixando conteúdo", JobPhase.BAIXANDO.label)
        }
        inBoth {
            JobPhase.entries.forEach { assertPlain(it.label); assertPlain(EngineCopy.phaseDetail(it)) }
            PalcoPhase.entries.forEach { assertPlain(phaseLabel(it)) }
        }
    }

    @Test
    fun `content is counted in natural words`() {
        assertEquals("1 content item", EngineCopy.contentCount(1))
        assertEquals("3 content items", EngineCopy.contentCount(3))
        assertEquals("2 of 4 content items", depotCountLabel(2, 4))
        assertEquals("3 items", EngineCopy.itemCount(3))
        pt {
            assertEquals("1 item de conteúdo", EngineCopy.contentCount(1))
            assertEquals("3 itens de conteúdo", EngineCopy.contentCount(3))
            assertEquals("2 de 4 itens de conteúdo", depotCountLabel(2, 4))
            assertEquals("Conteúdo 1002301", EngineCopy.contentLabel("1002301"))
        }
    }

    @Test
    fun `download progress never counts past the end`() {
        assertEquals("Content 1 of 2", EngineCopy.contentProgress(1, 2))
        assertEquals("Content 2 of 2", EngineCopy.contentProgress(3, 2))
        assertEquals("Downloading content…", EngineCopy.contentProgress(1, 1))
        assertEquals("Downloading content…", EngineCopy.contentProgress(null, null))
    }

    @Test
    fun `an item description that only repeats the number is hidden`() {
        assertEquals("", EngineCopy.contentDescription("Depot 1002301"))
        assertEquals("Windows Content", EngineCopy.contentDescription("Windows Depot"))
        assertEquals("Base game", EngineCopy.contentDescription("Base game"))
    }

    @Test
    fun `an owned game shows its size and not how it was made ready`() {
        val labels = librarySpecs(PalcoLibraryFocus("Game", goldberg = true, steamless = true)).map { it.label }
        assertEquals("Size", labels.first())
        labels.forEach(::assertPlain)
    }

    @Test
    fun `the line under the title counts once`() {
        val p = PalcoProcessing("a.zip", phase = PalcoPhase.DEPOTS, filesLabel = "0 of 2 content items")
        assertEquals("Content 1 of 2", detailLine(p.copy(detail = "Content 1 of 2")))
        assertTrue(detailLine(p).endsWith("0 of 2 content items"))
        assertEquals("Build 1 → 2 · 0 of 2 content items", detailLine(p.copy(detail = "Content 1 of 2", updateLabel = "Build 1 → 2")))
        // The rail already says "Downloading": only what adds to it is repeated under the title.
        assertEquals("Content 1 of 2", freshDetail(p.copy(detail = "Content 1 of 2")))
        assertEquals("Connecting to the server", freshDetail(p.copy(detail = "Conectando ao servidor")))
        assertEquals(null, freshDetail(p.copy(detail = "Baixando conteúdo", filesLabel = null)))
    }

    // ---- Console -------------------------------------------------------------------------------

    private val engineLines = listOf(
        "LUA lido · appid 1002300 · Fear & Hunger · 2 depot(s) selecionado(s) · goldberg=True steamless=False",
        "Destino: /sdcard/Games/Pc/Game ; depots: 1002301,1002302",
        "Connecting to Steam3... Done!",
        "Connecting to Steam3...",
        "Logging anonymously into Steam3... Done!",
        "Disconnected from Steam",
        "Connection to Steam failed. Trying again (#3)...",
        "Timeout connecting to Steam3.",
        "--- Starting download for depot 1002301 (1/2) [Size: 1.2 GB] ---",
        "Got AppInfo for 1002300",
        "Got depot key for 1002301 result: OK",
        "Processing depot 1002301",
        "Downloading depot 1002301 manifest",
        "Downloading depot 1002301",
        "Already have manifest 5893 for depot 1002301.",
        "Depot 1002301 - Downloaded 123 bytes (456 bytes uncompressed)",
        "Total downloaded: 123 bytes (456 bytes uncompressed) from 2 depots",
        "Steamless: processing 1/3 Game.exe (1234 bytes, priority 10)",
        "Steamless: Game.exe -> unpacked",
        "Steamless: Game.exe -> no Steam DRM detected",
        "Steamless: Game.exe -> failed (exit 1)",
        "Goldberg applied in bin: backups=['steam_api64.dll.valve']",
        "Goldberg applied to 1 dir(s)",
        "Goldberg: no steam_api files found in /sdcard/Games/Pc/Game",
        "Goldberg failed in bin: [Errno 2] steam_api64.dll",
        // Nobody planned for these.
        "Unhandled exception in SteamKit2.SteamClient: DepotDownloader stopped",
        "proot error: rootfs/opt/accela/dotnet not found",
        "Wrote .accela/meta.json and steam_appid.txt, steam_interfaces.txt, steam_settings",
        "libsteam_api.so.valve restored",
        "You must install .NET to run this application",
        "Steam PICS did not answer",
    )

    @Test
    fun `no engine line reaches the console with a backend name`() = inBoth {
        engineLines.forEach { line -> EngineCopy.log(line)?.let(::assertPlain) }
    }

    @Test
    fun `known lines read as sentences and keep the useful data`() {
        assertEquals("Connected to the server", EngineCopy.log("Connecting to Steam3... Done!"))
        assertEquals("Downloading content 1 of 2 · 1.2 GB", EngineCopy.log("--- Starting download for depot 1002301 (1/2) [Size: 1.2 GB] ---"))
        assertEquals("Game.exe: prepared", EngineCopy.log("Steamless: Game.exe -> unpacked"))
        assertEquals(EngineCopy.nothingExtra(), EngineCopy.log("Goldberg: no steam_api files found in /x"))
        pt {
            assertEquals("Baixando conteúdo 1 de 2 · 1.2 GB", EngineCopy.log("--- Starting download for depot 1002301 (1/2) [Size: 1.2 GB] ---"))
            assertEquals("Compatibilidade aplicada", EngineCopy.log("Goldberg applied to 1 dir(s)"))
            assertEquals("Nenhum ajuste extra é necessário para este jogo.", EngineCopy.nothingExtra())
        }
    }

    @Test
    fun `tool chatter is dropped and plain lines are untouched`() {
        assertNull(EngineCopy.log("steamless: [variant31.x64] trying unpacker"))
        assertEquals("45.2% Game/data.pak", EngineCopy.log("45.2% Game/data.pak"))
    }

    @Test
    fun `log sources lose the tool name`() {
        assertEquals("core.content", EngineCopy.module("core.depot"))
        assertEquals("core.prepare", EngineCopy.module("core.steamless"))
        assertEquals("core.compat", EngineCopy.module("core.goldberg"))
        assertEquals("core.zip", EngineCopy.module("core.zip"))
    }

    // ---- Failures ------------------------------------------------------------------------------

    @Test
    fun `failures say what happened without naming a part`() = inBoth {
        listOf(
            "E_USAGE", "E_ZIP", "E_LUA", "E_DEPOT", "E_DOWNLOAD", "E_STEAM", "E_STEAMLESS", "E_GOLDBERG",
            "E_RUNTIME", "E_CANCELLED", "E_INTERNAL", "E_SOMETHING_NEW", null,
        ).forEach { code ->
            val f = EngineCopy.failure(code, "Steamless failed", "DepotDownloader could not open steam_api64.dll")
            assertPlain(f.title)
            assertPlain(f.message)
            assertPlain(f.code)
            assertTrue(f.message.isNotBlank())
        }
    }

    @Test
    fun `a lost connection asks to check the network`() {
        assertEquals("Couldn't connect. Check your network and try again.", EngineCopy.failure("E_STEAM", null, "Steam PICS timeout").message)
        assertEquals(EngineCopy.noConnection(), EngineCopy.failure("E_DOWNLOAD", null, "Timeout connecting to Steam3").message)
        pt { assertEquals("Não foi possível conectar. Verifique a rede e tente de novo.", EngineCopy.noConnection()) }
    }

    private fun stopped(details: String, message: String = "DepotDownloader failed for depot 1002301 (exit code -6)") =
        EngineCopy.failure("E_DOWNLOAD", "Falha ao baixar depots", message, Json.parseToJsonElement(details).jsonObject)

    @Test
    fun `exit code -6 says the real reason when the engine knows it`() {
        // The same code for all of them: only the cause tells them apart.
        assertEquals("Not enough space" to "Free up 1.00 GB and try again.", stopped("""{"cause":"space","missing_bytes":1073741824}""").let { it.title to it.message })
        assertEquals("There isn't enough free space on this device.", stopped("""{"cause":"space","exit_code":-6}""").message)
        assertEquals("ACCELA couldn't write to the folder. Check the storage permission.", stopped("""{"cause":"denied"}""").message)
        assertEquals("This game's files are still in use by another download. Wait a moment and try again.", stopped("""{"cause":"locked"}""").message)
        assertEquals(EngineCopy.noConnection(), stopped("""{"cause":"connection","attempts":3}""").message)
        assertEquals(EngineCopy.noConnection(), stopped("""{"cause":"offline","exit_code":1}""").message)
    }

    @Test
    fun `a zip with the wrong key says so instead of blaming the network`() {
        val said = "The key in the zip doesn't open the content of depot 11: Encountered unexpected error downloading chunk ab: Padding is invalid and cannot be removed."
        val failure = stopped("""{"cause":"key","exit_code":null,"attempts":1}""", said)
        assertEquals("The key in this zip doesn't open the game's files. Get a new zip and try again.", failure.message)
        inBoth { stopped("""{"cause":"key"}""", said).let { assertPlain(it.title); assertPlain(it.message) } }
    }

    @Test
    fun `on a card the message names the card and not this device`() {
        val card = "\"dest\":\"/storage/1A2B-3C4D/Games/ACCELA/G\""
        assertEquals("Free up 1.00 GB on the SD card and try again.", stopped("""{"cause":"space","missing_bytes":1073741824,$card}""").message)
        assertEquals("There isn't enough free space on the SD card.", stopped("""{"cause":"space",$card}""").message)
        assertTrue("SD card" in stopped("""{"cause":"denied",$card}""").message)
        assertEquals("There isn't enough free space on the SD card.", stopped("""{$card}""", "No space left on device").message)
        // The internal storage under any of its names is still this device.
        for (dest in listOf("/sdcard/Games/G", "/storage/emulated/0/Games/G", "/storage/self/primary/G")) {
            assertEquals("There isn't enough free space on this device.", stopped("""{"cause":"space","dest":"$dest"}""").message)
        }
        assertTrue("FAT32" in stopped("""{"cause":"filesize",$card}""").message)
        inBoth { for (cause in listOf("space", "denied", "filesize")) assertPlain(stopped("""{"cause":"$cause",$card}""").message) }
    }

    @Test
    fun `every reason a folder is refused is explained without naming a part`() = inBoth {
        for (issue in DestinationIssue.entries) {
            for (text in listOf(StorageCopy.title(issue), StorageCopy.message(issue), StorageCopy.failure(issue).message)) {
                assertPlain(text)
                assertTrue(text.isNotBlank())
            }
            assertEquals("E_STORAGE", StorageCopy.failure(issue).code)
        }
        assertPlain(StorageCopy.cardRemoved().message)
    }

    @Test
    fun `an unknown reason keeps the code to report`() {
        val unknown = "The download stopped before it finished (code -6). Try again."
        assertEquals(unknown, stopped("""{"cause":null,"exit_code":-6}""").message)
        assertEquals(unknown, stopped("""{"cause":"crash","exit_code":-6}""").message)
    }

    @Test
    fun `a failed connection reads the same in the console`() {
        assertEquals(EngineCopy.noConnection(), EngineCopy.log("Error: InitializeSteam failed"))
        assertFalse(EngineCopy.scrub("Something about InitializeSteam").contains("Steam"))
    }

    @Test
    fun `connecting counts from the second attempt on`() {
        assertEquals("Connecting to the server…", EngineCopy.connecting(0))
        assertEquals("Connecting to the server… attempt 3", EngineCopy.connecting(3))
    }

    @Test
    fun `the failures of an engine without causes are recognised by their message`() {
        for (reason in listOf("Error: InitializeSteam failed", "Exception of type 'SteamKit2.AsyncJobFailedException' was thrown.", "Failed to retrieve any download servers.")) {
            assertEquals(EngineCopy.noConnection(), EngineCopy.failure("E_DOWNLOAD", null, "DepotDownloader failed for depot 1 (exit code 1): $reason").message)
        }
    }

    @Test
    fun `every cause reads plainly in both languages`() = inBoth {
        for (cause in listOf("space", "denied", "locked", "refused", "offline", "connection", "state", "crash")) {
            val f = stopped("""{"cause":"$cause"}""")
            assertPlain(f.title)
            assertPlain(f.message)
        }
        assertPlain(requireNotNull(EngineCopy.log("Depot 1002301 stopped (connection, exit code -6). Trying again (#2)")))
    }

    @Test
    fun `error codes stay searchable`() {
        assertEquals("E_CONTENT", EngineCopy.code("E_DEPOT"))
        assertEquals("E_SERVER", EngineCopy.code("E_STEAM"))
        assertEquals("E_PREPARATION", EngineCopy.code("E_STEAMLESS"))
        assertEquals("E_COMPATIBILITY", EngineCopy.code("E_GOLDBERG"))
        assertEquals("ServerInfoException", EngineCopy.code("SteamInfoException"))
        assertEquals("E_ZIP", EngineCopy.code("E_ZIP"))
    }

    // ---- Diagnostics ---------------------------------------------------------------------------

    @Test
    fun `the health check lists what works in plain words`() {
        val root = Json.parseToJsonElement(
            """{"ok":true,"engine_version":"1.6.0","lines":["rootfs: ok · dotnet: 9.0"],"checks":{
              "rootfs":{"ok":true},"python":{"ok":true},"proot":{"ok":true},"dotnet":{"ok":true},"depotdownloader":{"ok":true},
              "steamless":{"ok":false},"goldberg":{"ok":true},"genints":{"ok":true}}}""",
        ).jsonObject
        val lines = EngineCopy.health(root)
        assertTrue("Version: 1.6.0" in lines)
        assertTrue("Content download: ok" in lines)
        assertTrue("Preparation: failed" in lines)
        assertTrue("Compatibility: ok" in lines)
        inBoth { EngineCopy.health(root).forEach(::assertPlain) }
        assertEquals(emptyList<String>(), EngineCopy.health(Json.parseToJsonElement("{}").jsonObject))
    }

    @Test
    fun `the files step says whether it creates or checks`() {
        assertEquals("Preparing files 25…", EngineCopy.preparingFiles(25, checking = false))
        assertEquals("Checking files 1400…", EngineCopy.preparingFiles(1400, checking = true))
    }
}
