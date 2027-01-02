package com.tachibanalabs.accela.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Testes de [DepotListParser]/[DepotSelection] (seleção de depots) e
 * [GameNativeRegistrationDetector] (registro no GameNative via `.gamenative`/export).
 */
class DepotGameNativeTest {

    private val tempDir: File = Files.createTempDirectory("accela-depot-test").toFile()

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    // ---- Depots: fixture do 1002300 (Fear & Hunger) -------------------------------------------

    private val fearAndHungerJson = """
        {
          "appid": "1002300",
          "name": "Fear & Hunger",
          "buildid": "555",
          "depots": [
            {"id": "1002301", "name": "Content", "description": "Jogo base (Windows)", "size": 1019000000, "os": "windows", "language": "english", "manifest_id": "111"},
            {"id": "1002302", "name": "Content", "description": "Mac build", "size": 1524000000, "os": "mac", "language": "english", "manifest_id": "222"},
            {"id": "1002306", "name": "Russian Mac", "description": "Mac build (Russian)", "size": 1556000000, "os": "mac", "language": "russian", "manifest_id": "333"},
            {"id": "1002307", "name": "Russian Windows", "description": "Windows build (Russian)", "size": 1050000000, "os": "windows", "language": "russian", "manifest_id": "444"}
          ]
        }
    """.trimIndent()

    @Test
    fun `parser reads engine list and preselects only the Windows English depot`() {
        val list = DepotListParser.parse(fearAndHungerJson)
        assertEquals("1002300", list.appId)
        assertEquals("Fear & Hunger", list.name)
        assertEquals("555", list.buildId)
        assertEquals(steamHeaderUrl("1002300"), list.headerUrl)
        assertEquals(listOf("1002301", "1002302", "1002306", "1002307"), list.depots.map { it.id })
        assertEquals("111", list.depots[0].manifestId)
        assertEquals(1019000000L, list.depots[0].sizeBytes)
        assertEquals("windows", list.depots[0].os)

        // 1002301 Content Windows/English = único recomendado; Mac e Russian ficam excluídos.
        assertEquals(setOf("1002301"), list.defaultSelection)
        val byId = list.depots.associateBy { it.id }
        assertTrue(byId["1002301"]!!.recommended)
        assertFalse(byId["1002301"]!!.excluded)
        assertFalse(byId["1002302"]!!.recommended)
        assertTrue(byId["1002302"]!!.excluded)
        assertFalse(byId["1002306"]!!.recommended)
        assertTrue(byId["1002306"]!!.excluded)
        assertFalse(byId["1002307"]!!.recommended)
        assertTrue(byId["1002307"]!!.excluded)
        assertTrue(byId["1002302"]!!.blacklisted)

        assertEquals(1019000000L, list.totalBytes(setOf("1002301")))
        assertEquals(1019000000L, list.selectedDefaultBytes)
        assertEquals(5_149_000_000L, list.totalBytes)
    }

    @Test
    fun `heuristic flags allow showing all OSes and all languages`() {
        val list = DepotListParser.parse(fearAndHungerJson)
        // Mostrar todos os SOs: Mac entra; Russian continua excluído (idioma).
        val allOs = DepotSelection.recommend(list.depots, includeAllOs = true)
        val allOsById = allOs.associateBy { it.id }
        assertFalse(allOsById["1002302"]!!.excluded)
        assertTrue(allOsById["1002306"]!!.excluded) // Russian Mac ainda excluído por idioma
        assertTrue(allOsById["1002307"]!!.excluded)
        assertTrue(allOsById["1002301"]!!.recommended)

        // Tudo: todos recomendados.
        val everything = DepotSelection.recommend(list.depots, includeAllOs = true, includeOtherLanguages = true)
        assertTrue(everything.all { it.recommended && !it.excluded })
        assertEquals(4, everything.map { it.id }.toSet().size)
    }

    @Test
    fun `heuristic never excludes everything when only mac or only non-english depots exist`() {
        val onlyMac = listOf(
            Depot(id = "1", name = "Content", description = "Mac build", sizeBytes = 1000, os = "mac"),
            Depot(id = "2", name = "Content DLC", description = "Mac DLC", sizeBytes = 500, os = "mac", isDlc = true),
        )
        assertTrue(DepotSelection.recommend(onlyMac).all { it.recommended && !it.excluded })

        val onlyRussian = listOf(
            Depot(id = "1", name = "Russian Windows", description = "Windows (Russian)", sizeBytes = 1000, os = "windows"),
            Depot(id = "2", name = "Content", description = "Windows build", sizeBytes = 900, os = "windows", language = "russian"),
        )
        // Não há alternativa neutra/inglesa → mantém os dois (não deixa seleção vazia).
        assertTrue(DepotSelection.recommend(onlyRussian).all { it.recommended && !it.excluded })
    }

    private fun win(id: String, size: Long, language: String? = null, dlc: String? = null) =
        Depot(id = id, sizeBytes = size, os = "windows", language = language, isDlc = dlc != null, dlcAppId = dlc)

    private fun chosen(vararg depots: Depot, system: GameSystem = GameSystem.WINDOWS) =
        DepotSelection.defaultSelection(DepotSelection.recommend(depots.toList(), system = system))

    @Test
    fun `a game published more than once is counted and downloaded once`() {
        // Control, as Steam publishes it.
        val control = arrayOf(win("870781", 45_003_193_255), win("870782", 45_003_193_255), Depot(id = "870785", sizeBytes = 45_883_071_288, os = "macos"))
        assertEquals(setOf("870781"), chosen(*control))
        assertEquals(setOf("870781"), chosen(*control.reversedArray()))
        assertEquals(setOf("870785"), chosen(*control, system = GameSystem.MAC))

        // Resident Evil 6: almost the same size.
        assertEquals(setOf("221041"), chosen(win("221041", 18_450_757_272), win("221042", 17_930_000_001), win("221043", 18_242_799_561), win("221044", 18_550_469_454)))
        // One for Windows and one that says nothing about it.
        assertEquals(setOf("1"), chosen(win("1", 19_477_752_163), Depot(id = "2", sizeBytes = 19_478_721_311)))
        // Modern Warfare 2: the one that says it is in English, whatever its number.
        assertEquals(setOf("10182", "10186"), chosen(win("10182", 4_340_000_001), win("10183", 7_779_939_097), win("10186", 7_752_583_665, "english")))

        // Without the key of the first one, the other comes.
        assertEquals(setOf("870782"), chosen(control[0].copy(missing = true), control[1]) - "870781")
    }

    @Test
    fun `different content of a similar size all comes`() {
        val apart = arrayOf(
            win("1", 4_096_123), win("2", 4_096_123),
            win("3", 2L shl 30), win("4", 2L shl 30),
            win("5", 700_000_001, dlc = "50"), win("6", 700_000_001, dlc = "60"),
            // BioShock.
            win("7671", 1_591_355_821), win("7673", 1_623_508_062),
            win("8", 20_000_000_000), win("9", 21_000_000_000),
        )
        assertEquals(10, chosen(*apart).size)
    }

    @Test
    fun `the files in the package have the last word about a copy`() {
        fun packed(vararg files: String, at: Long? = 1_700_000_000) = PackedDepot(files.toSet(), at)
        val list = DepotList(depots = DepotSelection.recommend(listOf(win("1", 7_562_625_587), win("2", 7_460_862_464))))
        assertEquals("1", list.depots[1].copyOf)
        val game = packed("game.exe", "data/a.pak", "data/b.pak", "data/c.pak", "data/d.pak")

        assertEquals(setOf("1"), list.checked(mapOf("1" to game, "2" to game)).defaultSelection)
        // One file of its own, as a region's.
        assertEquals(setOf("1"), list.checked(mapOf("1" to game, "2" to packed("game.exe", "data/a.pak", "data/b.pak", "data/c.pak", "jp.bin"))).defaultSelection)
        // The other half of the game.
        val halves = list.checked(mapOf("1" to game, "2" to packed("data/e.pak", "data/f.pak", "game.exe")))
        assertEquals(setOf("1", "2"), halves.defaultSelection)
        assertEquals(null, halves.depots[1].copyOf)
        // The first was left behind years ago.
        val old = list.checked(mapOf("1" to game.copy(createdAtSec = 1_500_000_000), "2" to game))
        assertEquals(setOf("2"), old.defaultSelection)
        assertEquals("2", old.depots[0].copyOf)
        // Names that can't be read leave it as it was.
        assertEquals(setOf("1"), list.checked(emptyMap()).defaultSelection)
    }

    @Test
    fun `os and language are inferred from text when fields are absent`() {
        val raw = """
            [
              {"depot_id": 1, "description": "Content", "size_bytes": "1019 MB"},
              {"depot_id": 2, "description": "Mac version", "size_bytes": "1.42 GB"},
              {"depot_id": 3, "description": "Russian Windows", "size_bytes": 980000000},
              {"depot_id": 4, "description": "Linux build", "size_bytes": 1000000000},
              {"depot_id": 5, "description": "DLC Pack", "size_bytes": 50000000, "is_dlc": true, "dlc_app_id": "1002399"}
            ]
        """.trimIndent()
        val list = DepotListParser.parse(raw)
        assertEquals(listOf("1", "2", "3", "4", "5"), list.depots.map { it.id })
        val byId = list.depots.associateBy { it.id }
        assertEquals(1019L * 1024 * 1024, byId["1"]!!.sizeBytes) // 1019 MB
        assertFalse(byId["1"]!!.excluded)
        assertTrue(byId["2"]!!.excluded) // Mac
        assertTrue(byId["3"]!!.excluded) // Russian
        assertTrue(byId["4"]!!.excluded) // Linux
        assertFalse(byId["5"]!!.excluded) // DLC neutro fica recomendado
        assertTrue(byId["5"]!!.isDlc)
        assertEquals("1002399", byId["5"]!!.dlcAppId)
        assertEquals(setOf("1", "5"), list.defaultSelection)
    }

    @Test
    fun `parser accepts map form, array root, data wrapper and aliases`() {
        val mapForm = DepotListParser.parse(
            """{"app_id":123,"game_name":"Map Game","depots":{"10":{"name":"Base","size":1000,"os":["windows"]},"20":{"name":"Mac","size":2000,"operating_system":"macos"}}}""",
        )
        assertEquals("123", mapForm.appId)
        assertEquals("Map Game", mapForm.name)
        assertEquals(listOf("10", "20"), mapForm.depots.map { it.id })
        assertEquals(1000L, mapForm.depots[0].sizeBytes)
        assertEquals("windows", mapForm.depots[0].os)
        assertEquals("macos", mapForm.depots[1].os)
        assertEquals(setOf("10"), mapForm.defaultSelection)

        val wrapper = DepotListParser.parse(
            """{"ok":true,"data":{"appid":5,"name":"Wrapped","depots":[{"depot":5,"desc":"Main","size":"0.95 GB","platform":"Windows"}]}}""",
        )
        assertEquals("5", wrapper.appId)
        assertEquals("Wrapped", wrapper.name)
        assertEquals("Main", wrapper.depots.single().description)
        assertEquals((0.95 * 1024 * 1024 * 1024).toLong(), wrapper.depots.single().sizeBytes)
        assertEquals(setOf("5"), wrapper.defaultSelection)

        val arrayRoot = DepotListParser.parse("""[{"id":1,"name":"A","size":10}]""")
        assertEquals(listOf("1"), arrayRoot.depots.map { it.id })
        assertTrue(arrayRoot.appId.isEmpty())
    }

    @Test
    fun `explicit engine hints selected=false or excluded=true are respected`() {
        val list = DepotListParser.parse(
            """{"appid":1,"name":"Hints","depots":[
                {"id":"1","name":"Content","size":1000,"os":"windows"},
                {"id":"2","name":"Bonus","size":1000,"os":"windows","selected":false},
                {"id":"3","name":"Extras","size":1000,"os":"windows","excluded":true}
            ]}""",
        )
        assertEquals(setOf("1"), list.defaultSelection)
        assertTrue(list.depots.first { it.id == "2" }.excluded)
        assertTrue(list.depots.first { it.id == "3" }.excluded)
    }

    @Test
    fun `parseBytes handles human labels`() {
        assertEquals(512L, DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("512")))
        assertEquals(1024L, DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("1 KB")))
        assertEquals(1019L * 1024 * 1024, DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("1019 MB")))
        assertEquals((0.95 * 1024 * 1024 * 1024).toLong(), DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("0.95 GB")))
        assertEquals((1.4 * 1024 * 1024 * 1024).toLong(), DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("1,4 GB")))
        assertEquals(1024L * 1024 * 1024 * 1024, DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("1 TB")))
        assertEquals(0L, DepotListParser.parseBytes(null))
        assertEquals(0L, DepotListParser.parseBytes(kotlinx.serialization.json.JsonPrimitive("n/a")))
    }

    @Test
    fun `empty or garbage input parses to empty list without crashing`() {
        assertTrue(DepotListParser.parse("").depots.isEmpty())
        assertTrue(DepotListParser.parse("{}").depots.isEmpty())
    }

    // ---- GameNative registration detection -----------------------------------------------------

    private fun gameDir(name: String): File = File(tempDir, name).apply { mkdirs() }

    @Test
    fun `detects dot gamenative JSON and legacy integer formats`() {
        val dir = gameDir("Custom A")
        File(dir, ".gamenative").writeText("""{"appId":1704030971,"steamgriddbFetched":true}""")
        val reg = GameNativeRegistrationDetector.detect(dir, tempDir)!!
        assertEquals(1704030971, reg.appId)
        assertEquals("CUSTOM_GAME", reg.source)
        assertEquals(".gamenative", reg.evidence)
        assertEquals("gamenative://run?appid=1704030971&gamesource=CUSTOM_GAME", reg.runUri)

        val legacy = gameDir("Custom B")
        File(legacy, ".gamenative").writeText("601437197")
        assertEquals(601437197, GameNativeRegistrationDetector.readDotGamenativeAppId(legacy))
    }

    @Test
    fun `parses export files in Thor ini format, plain integer and json`() {
        val dir = gameDir("Megabonk")
        val pcgame = File(tempDir, "Megabonk.pcgame").apply { writeText("[app_id] 601437197\n[game_source] CUSTOM_GAME\n") }
        val reg = GameNativeRegistrationDetector.detect(dir, tempDir)!!
        assertEquals(601437197, reg.appId)
        assertEquals("CUSTOM_GAME", reg.source)
        assertEquals("export:Megabonk.pcgame", reg.evidence)

        val steamDir = gameDir("Hotline Miami 2_ Wrong Number")
        File(tempDir, "Hotline Miami 2_ Wrong Number.steam").writeText("274170")
        val steamReg = GameNativeRegistrationDetector.detect(steamDir, tempDir)!!
        assertEquals(274170, steamReg.appId)
        assertEquals("STEAM", steamReg.source)

        val jsonExport = File(tempDir, "Json Game.pcgame").apply { writeText("""{"appId":4242,"game_source":"gog"}""") }
        val jsonReg = GameNativeRegistrationDetector.parseExportFile(jsonExport)!!
        assertEquals(4242, jsonReg.appId)
        assertEquals("GOG", jsonReg.source)

        val keyValue = File(tempDir, "KV.pcgame").apply { writeText("app_id=99\ngame_source=EPIC\n") }
        val kvReg = GameNativeRegistrationDetector.parseExportFile(keyValue)!!
        assertEquals(99, kvReg.appId)
        assertEquals("EPIC", kvReg.source)

        val invalid = File(tempDir, "Broken.pcgame").apply { writeText("sem numero") }
        assertNull(GameNativeRegistrationDetector.parseExportFile(invalid))
        assertNotNull(pcgame)
    }

    @Test
    fun `export filename matching normalizes punctuation and dot gamenative wins on conflict`() {
        val dir = gameDir("No Im Not A Human")
        File(tempDir, "No, I'm not a Human.pcgame").writeText("[app_id] 777001\n[game_source] CUSTOM_GAME\n")
        val reg = GameNativeRegistrationDetector.detect(dir, tempDir)!!
        assertEquals(777001, reg.appId)

        // .gamenative divergente do export: o da pasta manda (CUSTOM_GAME).
        val conflictDir = gameDir("Conflict")
        File(conflictDir, ".gamenative").writeText("""{"appId":111}""")
        File(tempDir, "Conflict.pcgame").writeText("[app_id] 222\n[game_source] CUSTOM_GAME\n")
        val conflict = GameNativeRegistrationDetector.detect(conflictDir, tempDir)!!
        assertEquals(111, conflict.appId)
        assertEquals(".gamenative", conflict.evidence)

        // Sem export e sem .gamenative → null.
        assertNull(GameNativeRegistrationDetector.detect(gameDir("Plain Game"), tempDir))

        assertEquals("gamenative://run?appid=42&gamesource=STEAM", buildGameNativeRunUri(42, "steam"))
    }
}
