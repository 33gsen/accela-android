package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/**
 * Testes do [GameLibraryScanner] (varredura, meta.json tolerante, Goldberg, capa, jogos
 * pré-existentes do Thor, arquivos soltos, permissão negada e atualização de meta).
 */
class GameLibraryScannerTest {

    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("accela-lib-test").toFile()
        // remove o próprio diretório para usar um nome controlado
        root.delete()
        root.mkdirs()
    }

    @After
    fun tearDown() {
        runCatching { root.walkTopDown().forEach { runCatching { it.setReadable(true, false); it.setExecutable(true, false) } } }
        root.deleteRecursively()
    }

    private fun write(path: String, content: String = "x"): File {
        val f = File(root, path)
        f.parentFile?.mkdirs()
        f.writeText(content)
        return f
    }

    private fun bytes(path: String, size: Int): File {
        val f = File(root, path)
        f.parentFile?.mkdirs()
        f.writeBytes(ByteArray(size) { 1 })
        return f
    }

    private fun metaJson(
        appId: String = "1002300",
        name: String = "Fear & Hunger",
        headerUrl: String? = null,
        extra: String = "",
    ): String = buildString {
        append("""{"appid":"$appId","name":"$name"""")
        if (headerUrl != null) append(""","header_url":"$headerUrl"""")
        if (extra.isNotEmpty()) append(",$extra")
        append("}")
    }

    private fun buildThorLikeLibrary() {
        // Jogo gerenciado pelo ACCELA com Goldberg aplicado (steam_settings + steam_appid.txt + .valve).
        write(
            "Fear & Hunger/.accela/meta.json",
            metaJson(
                extra = """"depots":[{"id":"1002301","name":"Content","size":1019000000,"os":"windows"},{"id":"1002307","name":"Russian Windows","size":1050000000,"language":"russian"}],
                    "manifests":["1002301_123.manifest"],"buildid":"555","goldberg":true,"steamless":true,
                    "size":4800000000,"installed_at":"2026-12-16T21:02:00Z","source":"hubcap","zip_name":"accela_fetch_1002300.zip"""",
            ),
        )
        bytes("Fear & Hunger/Game.exe", 1000)
        write("Fear & Hunger/steam_appid.txt", "1002300")
        write("Fear & Hunger/steam_settings/configs.main.ini", "x")
        bytes("Fear & Hunger/sub/steam_api64.dll.valve", 50)
        write("Fear & Hunger/.accela/cover.jpg", "cover-bytes")

        // Jogo com Goldberg em subpasta (Binaries/Win64) e meta com aliases camelCase.
        write(
            "Hollow Knight/.accela/meta.json",
            """{"app_id":367520,"game_name":"Hollow Knight","headerUrl":"https://cdn.example/hk.jpg","build_id":"999",
               "manifest_size":2400000000,"installedAt":"2026-12-15T18:30:00Z","depots":[367520,367521],
               "manifests":[{"manifest_id":"m1"},{"file":"m2"}],"goldberg":false,"steamless":false}""",
        )
        bytes("Hollow Knight/Hollow Knight.exe", 2000)
        write("Hollow Knight/Binaries/Win64/steam_api64.dll", "dll")
        write("Hollow Knight/Binaries/Win64/steam_api64.dll.valve", "orig")
        write("Hollow Knight/coverh.png", "png")
        write("Hollow Knight/Binaries/Win64/steam_settings/steam_interfaces.txt", "iface")

        // Jogo pré-existente (sem meta) registrado no GameNative via export .pcgame (formato do Thor).
        bytes("Megabonk/Megabonk.exe", 300)
        write("Megabonk.pcgame", "[app_id] 601437197\n[game_source] CUSTOM_GAME\n")

        // Jogo pré-existente com export .steam (appId Steam simples) → capa Steam + gameNative STEAM.
        bytes("Hotline Miami 2_ Wrong Number/Game.exe", 400)
        write("Hotline Miami 2_ Wrong Number.steam", "274170")

        // Export com nome "sanitizado" diferente do nome da pasta (normalização de pontuação).
        bytes("No Im Not A Human/Game.exe", 500)
        write("No, I'm not a Human.pcgame", "[app_id] 777001\n[game_source] CUSTOM_GAME")

        // Jogo com .gamenative dentro da pasta (custom game do GameNative, sem export).
        bytes("Until-Then-AnkerGames/UntilThen.exe", 600)
        write("Until-Then-AnkerGames/.gamenative", """{"appId":1704030971,"steamgriddbFetched":true}""")

        // Pasta vazia (não deve estar "pronta para jogar").
        File(root, "Empty Folder").mkdirs()

        // Arquivos soltos e pastas ocultas que devem ser ignorados.
        write("Read_Me_Instructions.txt", "leia-me")
        write(".gamenative", """{"appId":1704030971}""")
        write("random.zip", "zip")
        bytes(".hidden/Game.exe", 100)
    }

    @Test
    fun `scan lists game directories only and ignores loose files and hidden dirs`() {
        buildThorLikeLibrary()
        val result = GameLibraryScanner.scan(root)
        assertTrue(result.accessible)
        assertTrue(result.errors.isEmpty())
        assertEquals(
            listOf("Empty Folder", "Fear & Hunger", "Hollow Knight", "Hotline Miami 2_ Wrong Number", "Megabonk", "No Im Not A Human", "Until-Then-AnkerGames"),
            result.games.map { it.name },
        )
        assertFalse(result.games.any { it.name == ".hidden" || it.name == "Read_Me_Instructions.txt" || it.name == "random.zip" })
    }

    @Test
    fun `managed game reads meta, Goldberg detection, cover and excluded size`() {
        buildThorLikeLibrary()
        val result = GameLibraryScanner.scan(root)
        val fh = result.games.first { it.name == "Fear & Hunger" }

        assertTrue(fh.hasMeta)
        assertTrue(fh.readyToPlay)
        assertEquals("1002300", fh.appId)
        assertEquals(steamHeaderUrl("1002300"), fh.headerUrl)
        assertEquals(File(root, "Fear & Hunger/.accela/cover.jpg").absolutePath, fh.coverPath)
        assertEquals(GoldbergStatus.APPLIED, fh.goldberg)
        assertTrue(fh.goldbergApplied)
        assertEquals(true, fh.steamless)
        assertEquals("555", fh.buildId)
        assertTrue(fh.hasExecutable)
        assertEquals(listOf("1002301", "1002307"), fh.depots.map { it.id })
        assertEquals(listOf("1002301_123.manifest"), fh.manifests)
        assertEquals("2026-12-16T21:02:00Z", fh.installedAt)
        assertNotNull(fh.meta)
        // 1000 (Game.exe) + 7 (steam_appid.txt "1002300") + 1 (steam_settings) + 50 (.valve) = 1058; .accela fica de fora
        assertEquals(1058L, fh.sizeBytes)
        // detection details
        val det = fh.goldbergDetection!!
        assertTrue(det.steamSettingsDir)
        assertTrue(det.steamAppIdTxt)
        assertTrue(det.valveBackups.any { it.endsWith("steam_api64.dll.valve") })
    }

    @Test
    fun `unmanaged pre-existing game is enriched from steam export and alias meta is parsed`() {
        buildThorLikeLibrary()
        val result = GameLibraryScanner.scan(root)

        // Hollow Knight: aliases camelCase + Goldberg em subpasta.
        val hk = result.games.first { it.name == "Hollow Knight" }
        assertEquals("367520", hk.appId)
        assertEquals("https://cdn.example/hk.jpg", hk.headerUrl)
        assertEquals(GoldbergStatus.APPLIED, hk.goldberg)
        assertTrue(hk.goldbergDetection!!.valveBackups.any { it.contains("Binaries/Win64") })
        assertTrue(hk.goldbergDetection!!.steamSettingsDir)
        assertEquals(File(root, "Hollow Knight/coverh.png").absolutePath, hk.coverPath)
        assertEquals(listOf("367520", "367521"), hk.depots.map { it.id })
        assertEquals(listOf("m1", "m2"), hk.manifests)
        assertEquals("999", hk.buildId)
        assertEquals(false, hk.steamless)
        // depots em meta com só IDs não são excluídos pela heurística de idioma/SO
        assertTrue(hk.depots.all { it.recommended })

        // Hotline Miami 2: export .steam com appId simples → AppID Steam + capa Steam + registro STEAM.
        val hm = result.games.first { it.name == "Hotline Miami 2_ Wrong Number" }
        assertFalse(hm.hasMeta)
        assertTrue(hm.hasExecutable)
        assertTrue(hm.readyToPlay)
        assertEquals("274170", hm.appId)
        assertEquals(steamHeaderUrl("274170"), hm.headerUrl)
        val hmReg = hm.gameNative!!
        assertEquals(274170, hmReg.appId)
        assertEquals("STEAM", hmReg.source)
        assertEquals("export:Hotline Miami 2_ Wrong Number.steam", hmReg.evidence)
        assertEquals(GoldbergStatus.NOT_APPLIED, hm.goldberg)

        // Megabonk: export .pcgame do Thor → custom game; id NÃO vira AppID Steam.
        val mb = result.games.first { it.name == "Megabonk" }
        assertNull(mb.appId)
        assertNull(mb.headerUrl)
        val mbReg = mb.gameNative!!
        assertEquals(601437197, mbReg.appId)
        assertEquals("CUSTOM_GAME", mbReg.source)
        assertEquals("export:Megabonk.pcgame", mbReg.evidence)
        assertTrue(mbReg.runUri.contains("appid=601437197"))
        assertTrue(mbReg.runUri.contains("gamesource=CUSTOM_GAME"))

        // No Im Not A Human: casa com "No, I'm not a Human.pcgame" por nome normalizado.
        val no = result.games.first { it.name == "No Im Not A Human" }
        assertEquals(777001, no.gameNative?.appId)
        assertEquals("CUSTOM_GAME", no.gameNative?.source)

        // Until-Then-AnkerGames: .gamenative dentro da pasta → custom game.
        val until = result.games.first { it.name == "Until-Then-AnkerGames" }
        assertEquals(1704030971, until.gameNative?.appId)
        assertEquals("CUSTOM_GAME", until.gameNative?.source)
        assertEquals(".gamenative", until.gameNative?.evidence)
        assertNull(until.appId)

        // Pasta vazia: não pronta para jogar.
        val empty = result.games.first { it.name == "Empty Folder" }
        assertFalse(empty.hasMeta)
        assertFalse(empty.hasExecutable)
        assertFalse(empty.readyToPlay)
        assertEquals(0L, empty.sizeBytes)
    }

    @Test
    fun `scan of missing or unreadable root is tolerant`() {
        val missing = GameLibraryScanner.scan(File(root, "does-not-exist"))
        assertFalse(missing.accessible)
        assertTrue(missing.games.isEmpty())
        assertTrue(missing.errors.single().contains("not found"))

        val fileAsRoot = File(root, "file.txt").apply { writeText("x") }
        val notDir = GameLibraryScanner.scan(fileAsRoot)
        assertFalse(notDir.accessible)
        assertTrue(notDir.errors.single().contains("not a folder"))

        // Permissão negada: só é possível simular quando o processo não é root.
        val locked = File(root, "locked-root").apply { mkdirs() }
        File(locked, "Game").mkdirs()
        Files.setPosixFilePermissions(locked.toPath(), PosixFilePermissions.fromString("---------"))
        try {
            val result = GameLibraryScanner.scan(locked)
            if (!locked.canRead()) {
                assertFalse(result.accessible)
                assertTrue(result.errors.single().contains("No permission"))
            }
        } finally {
            Files.setPosixFilePermissions(locked.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"))
        }
    }

    @Test
    fun `unreadable game subfolder does not crash the scan`() {
        write("Game A/Game.exe", "exe")
        val lockedSub = File(root, "Game A/secret").apply { mkdirs() }
        write("Game A/secret/data.bin", "abc")
        Files.setPosixFilePermissions(lockedSub.toPath(), PosixFilePermissions.fromString("---------"))
        try {
            val result = GameLibraryScanner.scan(root)
            assertTrue(result.accessible)
            val game = result.games.first { it.name == "Game A" }
            assertTrue(game.hasExecutable)
            if (!lockedSub.canRead()) {
                // Tamanho ignora a subpasta ilegível, mas o jogo aparece normalmente.
                assertEquals(3L, game.sizeBytes)
            }
        } finally {
            Files.setPosixFilePermissions(lockedSub.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"))
        }
    }

    @Test
    fun `meta codec writes canonical keys and decodes tolerant aliases`() {
        val meta = GameMeta(
            appId = "1002300",
            name = "Fear & Hunger",
            headerUrl = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
            depots = listOf(
                Depot(id = "1002301", name = "Content", description = "Jogo base", sizeBytes = 1019000000, os = "windows"),
                Depot(id = "1002307", name = "Russian Windows", sizeBytes = 1050000000, os = "windows", language = "russian", excluded = true, recommended = false),
            ),
            manifests = listOf("1002301_123.manifest", "1002307_456.manifest"),
            buildId = "555",
            goldberg = true,
            steamless = true,
            sizeBytes = 4800000000,
            installedAt = "2026-12-16T21:02:00Z",
            installedAtMillis = 1_797_454_920_000L,
            updatedAt = "2026-12-16T21:10:00Z",
            source = "hubcap",
            zipName = "accela_fetch_1002300.zip",
        )
        val encoded = GameMetaCodec.encode(meta)
        val obj: JsonObject = Json.parseToJsonElement(encoded).jsonObject
        // Chaves canônicas do contrato acordado com lead/engine-port.
        for (key in listOf("appid", "name", "header_url", "depots", "manifests", "buildid", "goldberg", "steamless", "size", "installed_at", "updated_at", "source", "zip_name")) {
            assertTrue("faltou chave canônica '$key' em:\n$encoded", obj.containsKey(key))
        }
        assertEquals("1002300", obj["appid"]!!.jsonPrimitive.content)
        assertEquals("555", obj["buildid"]!!.jsonPrimitive.content)

        val decoded = GameMetaCodec.decode(encoded)!!
        assertEquals(meta.appId, decoded.appId)
        assertEquals(meta.name, decoded.name)
        assertEquals(meta.headerUrl, decoded.headerUrl)
        assertEquals(meta.buildId, decoded.buildId)
        assertEquals(true, decoded.goldberg)
        assertEquals(true, decoded.steamless)
        assertEquals(4_800_000_000L, decoded.sizeBytes)
        assertEquals("2026-12-16T21:02:00Z", decoded.installedAt)
        assertEquals(java.time.Instant.parse("2026-12-16T21:02:00Z").toEpochMilli(), decoded.installedAtMillis)
        assertEquals("hubcap", decoded.source)
        assertEquals("accela_fetch_1002300.zip", decoded.zipName)
        assertEquals(listOf("1002301", "1002307"), decoded.depots.map { it.id })
        assertEquals(1019000000L, decoded.depots[0].sizeBytes)
        assertEquals("windows", decoded.depots[0].os)
        assertEquals(true, decoded.depots[1].excluded)
        assertEquals(listOf("1002301_123.manifest", "1002307_456.manifest"), decoded.manifests)

        // Aliases na leitura (meta escrito por engine/outra versão).
        val alias = GameMetaCodec.decode(
            """{"app_id":42,"game_name":"Alias Game","headerUrl":"https://x/y.jpg","build_id":"b1",
                "total_size":"1.5 GB","installedAt":"2026-12-01T10:00:00Z","goldberg_applied":true,
                "depots":{"100":1,"200":{"name":"DLC","is_dlc":true,"size":1000}},
                "manifest_ids":["a","b"],"archive":"z.zip","origin":"zip"}""",
        )!!
        assertEquals("42", alias.appId)
        assertEquals("Alias Game", alias.name)
        assertEquals("https://x/y.jpg", alias.headerUrl)
        assertEquals("b1", alias.buildId)
        assertEquals(1_610_612_736L, alias.sizeBytes) // 1.5 * 1024^3 truncado
        assertEquals("2026-12-01T10:00:00Z", alias.installedAt)
        assertEquals(true, alias.goldberg)
        assertEquals(listOf("100", "200"), alias.depots.map { it.id })
        assertTrue(alias.depots[1].isDlc)
        assertEquals(listOf("a", "b"), alias.manifests)
        assertEquals("z.zip", alias.zipName)
        assertEquals("zip", alias.source)

        assertNull(GameMetaCodec.decode("não é json"))
        assertNull(GameMetaCodec.decode(""))
    }

    @Test
    fun `updateGoldbergMeta updates existing meta and creates minimal meta for pre-existing games`() {
        buildThorLikeLibrary()
        val fhDir = File(root, "Fear & Hunger")
        // Simula engine removendo Goldberg: meta passa a false, resto preservado.
        val updated = GameLibraryScanner.updateGoldbergMeta(fhDir, applied = false)
        assertNotNull(updated)
        assertEquals(false, updated!!.goldberg)
        assertNotNull(updated.updatedAt)
        val reread = GameLibraryScanner.readMeta(fhDir)!!
        assertEquals(false, reread.goldberg)
        assertEquals("1002300", reread.appId)
        assertEquals("Fear & Hunger", reread.name)
        assertEquals("555", reread.buildId)
        assertEquals(listOf("1002301_123.manifest"), reread.manifests)

        // Jogo pré-existente sem meta (Megabonk): cria meta mínimo.
        val mbDir = File(root, "Megabonk")
        assertNull(GameLibraryScanner.readMeta(mbDir))
        val created = GameLibraryScanner.updateGoldbergMeta(mbDir, applied = true)
        assertNotNull(created)
        assertEquals(true, created!!.goldberg)
        assertEquals("Megabonk", created.name)
        assertEquals("", created.appId)
        assertNotNull(created.installedAt)
        assertEquals("accela", created.source)
        val metaFile = File(mbDir, ".accela/meta.json")
        assertTrue(metaFile.isFile)
        assertFalse(File(mbDir, ".accela/meta.json.tmp").exists())

        // Pasta inexistente → null, sem crash.
        assertNull(GameLibraryScanner.updateGoldbergMeta(File(root, "Nope"), applied = true))
    }

    @Test
    fun `meta with invalid json is ignored but game still shows up`() {
        write("Broken Meta/.accela/meta.json", "{ não é json")
        bytes("Broken Meta/Game.exe", 10)
        val item = GameLibraryScanner.scan(root).games.first { it.name == "Broken Meta" }
        assertFalse(item.hasMeta)
        assertNull(item.meta)
        assertTrue(item.hasExecutable)
        assertTrue(item.readyToPlay)
    }

    @Test
    fun `scan errors follow the selected language`() {
        try {
            AppText.setLanguageForTest(AppLanguage.PT_BR)
            val missing = GameLibraryScanner.scan(File(root, "does-not-exist-pt"))
            assertFalse(missing.accessible)
            assertTrue(missing.errors.single().contains("Pasta destino não encontrada"))
        } finally {
            AppText.setLanguageForTest(AppLanguage.EN)
        }
    }

    @Test
    fun `detectGoldberg and computeSize helpers work on a single game`() {
        buildThorLikeLibrary()
        val hk = File(root, "Hollow Knight")
        val detection = GameLibraryScanner.detectGoldberg(hk)
        assertTrue(detection.applied)
        assertTrue(detection.steamApiFiles.any { it.endsWith("steam_api64.dll") })
        // Valor exato: Hollow Knight.exe(2000) + steam_api64.dll(3) + .valve(4) + coverh.png(3) + steam_interfaces.txt(5)
        assertEquals(2015L, GameLibraryScanner.computeSize(hk))
    }

    @Test
    fun `half a download weighs what was written, not the size its files will have`() {
        buildThorLikeLibrary()
        val hk = File(root, "Hollow Knight")
        val exeHalfway = { file: File -> if (file.name == "Hollow Knight.exe") 512L else 4096L }
        assertEquals("small files take a whole block and still count their own size", 527L, GameLibraryScanner.writtenSize(hk, exeHalfway))
        assertEquals("the system doesn't say", 2015L, GameLibraryScanner.writtenSize(hk) { null })
    }
}
