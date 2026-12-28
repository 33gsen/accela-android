package com.tachibanalabs.accela.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testes do porte de `ui/dialogs/fetchmanifest.py` (fixtures plausíveis/reais do Hubcap).
 */
class HubcapFiltersTest {

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    // ---- Extração tolerante de campos ---------------------------------------------------------

    @Test
    fun `extractName accepts game_name, name and title in order and trims`() {
        assertEquals("Fear & Hunger", HubcapFilters.extractName(json("""{"game_name":"  Fear & Hunger  "}""")))
        assertEquals("Fear & Hunger", HubcapFilters.extractName(json("""{"name":"Fear & Hunger"}""")))
        assertEquals("Fear & Hunger", HubcapFilters.extractName(json("""{"title":"Fear & Hunger"}""")))
        // Ordem de preferência: game_name vence name/title
        assertEquals("A", HubcapFilters.extractName(json("""{"game_name":"A","name":"B","title":"C"}""")))
        // Ignora valores não-string e vazios
        assertEquals("B", HubcapFilters.extractName(json("""{"game_name":"   ","name":"B"}""")))
        assertEquals("", HubcapFilters.extractName(json("""{"game_name":123,"name":null}""")))
        assertEquals("", HubcapFilters.extractName(json("""{}""")))
    }

    @Test
    fun `extractAppId accepts game_id, appid, app_id and id including numbers`() {
        assertEquals("1002300", HubcapFilters.extractAppId(json("""{"game_id":1002300}""")))
        assertEquals("1002300", HubcapFilters.extractAppId(json("""{"game_id":"1002300"}""")))
        assertEquals("1002300", HubcapFilters.extractAppId(json("""{"appid":1002300}""")))
        assertEquals("1002300", HubcapFilters.extractAppId(json("""{"app_id":" 1002300 "}""")))
        assertEquals("1002300", HubcapFilters.extractAppId(json("""{"id":1002300}""")))
        assertEquals("", HubcapFilters.extractAppId(json("""{"appid":null,"id":null}""")))
        assertEquals("", HubcapFilters.extractAppId(json("""{}""")))
        // Ordem de preferência: game_id > appid > app_id > id
        assertEquals("1", HubcapFilters.extractAppId(json("""{"game_id":1,"appid":2,"app_id":3,"id":4}""")))
    }

    @Test
    fun `extractManifestSize is tolerant to numeric strings and floats`() {
        assertEquals(1_400_000L, HubcapFilters.extractManifestSize(json("""{"manifest_size":1400000}""")))
        assertEquals(1_400_000L, HubcapFilters.extractManifestSize(json("""{"manifest_size":"1400000"}""")))
        assertEquals(1200L, HubcapFilters.extractManifestSize(json("""{"manifest_size":1200.9}""")))
        assertEquals(0L, HubcapFilters.extractManifestSize(json("""{"manifest_size":"abc"}""")))
        assertEquals(0L, HubcapFilters.extractManifestSize(json("""{}""")))
        assertEquals(0L, HubcapFilters.extractManifestSize(json("""{"manifest_size":null}""")))
    }

    @Test
    fun `manifest_available defaults to true and only false hides`() {
        assertTrue(HubcapFilters.extractManifestAvailable(json("""{}""")))
        assertTrue(HubcapFilters.extractManifestAvailable(json("""{"manifest_available":true}""")))
        assertTrue(HubcapFilters.extractManifestAvailable(json("""{"manifest_available":null}""")))
        assertFalse(HubcapFilters.extractManifestAvailable(json("""{"manifest_available":false}""")))
        assertFalse(HubcapFilters.extractManifestAvailable(json("""{"manifest_available":"false"}""")))
        assertFalse(HubcapFilters.extractManifestAvailable(json("""{"manifest_available":0}""")))
    }

    // ---- Blacklist de nome --------------------------------------------------------------------

    @Test
    fun `blacklisted names match the desktop patterns`() {
        val blocked = listOf(
            "Fear & Hunger Soundtrack",
            "Fear & Hunger - OST",
            "Fear & Hunger Original Soundtrack",
            "Fear & Hunger Demo",
            "Hollow Knight: Voidheart Edition DLC",
            "Some Game - Season Pass",
            "Some Game Artbook",
            "Some Game Wallpapers",
            "Some Game Dedicated Server",
            "Some Game Digital Content",
            "Some Game Trailer",
            "Some Game Beta",
            "Some Game Benchmark",
            "Some Game Piano Collection",
            "Some Game Orchestral",
            "Some Game World Tour",
            "Some Game The Final Hours",
            "Some Game Seekers Edition",
            "Some Game Ultimate Collection",
            "Some Game Mini Soundtrack",
            "Some Game Extra Tracks",
            "Some Game Trial Version",
            "Some Game 3D Print Model",
            "Some Game Mod Organizer",
            "Some Game Graphic Novel",
            "Some Game Short",
            "Some Game Teaser",
            "Some Game Upgrades",
            "Some Game Free Edition",
            "Some Game Content Pack",
            "Some Game Concert",
            "Some Game Video",
            "Some Game SDK",
            "Some Game Tool",
        )
        for (name in blocked) {
            assertTrue("esperava blacklist: $name", HubcapFilters.isBlacklistedName(name))
        }
    }

    @Test
    fun `legit games are not blacklisted`() {
        val allowed = listOf(
            "Fear & Hunger",
            "Fear & Hunger 2: Termina",
            "Hollow Knight",
            "Hollow Knight: Silksong",
            "Resident Evil 4",
            "Baldur's Gate 3",
            "ELDEN RING",
            "Portal 2",
            "Ghost", // "ost" dentro de palavra não conta (\b)
            "Lost", // idem
            "Costume Quest",
            "The Binding of Isaac: Rebirth",
            "VHOLUME",
            "Dread Hungers",
        )
        for (name in allowed) {
            assertFalse("não deveria ser blacklist: $name", HubcapFilters.isBlacklistedName(name))
        }
    }

    @Test
    fun `blacklisted results include flags and meta tokens`() {
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","is_dlc":true}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","is_demo":true}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","is_tool":true}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","is_server":true}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","is_soundtrack":true}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","type":"DLC"}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","app_type":"Soundtrack"}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","content_type":"video"}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","category":"tool"}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","kind":"demo"}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","tags":["Music","Action"]}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","genres":["Soundtrack"]}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","categories":["Season Pass"]}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Anything","types":["beta"]}""")))
        // Nome blacklisted sem meta
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"Hollow Knight Soundtrack"}""")))
        // Jogo normal
        assertFalse(HubcapFilters.isBlacklistedResult(json("""{"name":"Fear & Hunger","type":"game","tags":["RPG","Horror"],"genres":["Indie"]}""")))
        // Flags false explícitas não bloqueiam (string "false" também não)
        assertFalse(HubcapFilters.isBlacklistedResult(json("""{"name":"Fear & Hunger","is_dlc":false,"is_demo":"false","type":"game"}""")))
    }

    // ---- Variantes de mídia -------------------------------------------------------------------

    @Test
    fun `media variants follow size thresholds from the desktop`() {
        // ≤ 5000 + sufixo de idioma entre parênteses
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger (English)","manifest_size":5000}""")))
        assertFalse(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger (English)","manifest_size":5001}""")))
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger (Russian)","manifest_size":4999}""")))
        // Só no fim do nome (regex ancorada em $)
        assertFalse(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger (English) Edition","manifest_size":1000}""")))
        // ≤ 2000 + trailer/short/teaser/turrets/behind the scenes
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Trailer","manifest_size":2000}""")))
        assertFalse(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Trailer","manifest_size":2001}""")))
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Short","manifest_size":1500}""")))
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Teaser","manifest_size":1500}""")))
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Turrets","manifest_size":1500}""")))
        assertTrue(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Behind the Scenes","manifest_size":1500}""")))
        // Tamanho ausente/0 → nunca é variante de mídia
        assertFalse(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger Trailer"}""")))
        assertFalse(HubcapFilters.isLikelyMediaVariant(json("""{"name":"Fear & Hunger (English)","manifest_size":0}""")))
    }

    // ---- Score de relevância / ordenação ------------------------------------------------------

    @Test
    fun `relevance score matches the desktop formula exactly`() {
        // Fear & Hunger: 2500 (prefixo) + 1500 (palavra) + 350 (token) - 35 (len 11-4) + 120 (tamanho)
        assertEquals(4435, HubcapFilters.relevanceScore(json("""{"name":"Fear & Hunger","manifest_size":1400000}"""), "fear"))
        // Fear & Loathing: 2500 + 1500 + 350 - 45 + 120 = 4425
        assertEquals(4425, HubcapFilters.relevanceScore(json("""{"name":"Fear & Loathing","manifest_size":1100000}"""), "fear"))
        // Fear Unleashed: 2500 + 1500 + 350 - 50 + 120 = 4420
        assertEquals(4420, HubcapFilters.relevanceScore(json("""{"name":"Fear Unleashed","manifest_size":1700000}"""), "fear"))
        // Fear the Night: 2500 + 1500 + 350 - 50 + 119 = 4419 (log10(900001)*20 = 119.08)
        assertEquals(4419, HubcapFilters.relevanceScore(json("""{"name":"Fear the Night","manifest_size":900000}"""), "fear"))
        // Fear & Hunger 2: Termina (len 21): 2500 + 1500 + 350 - 85 + 120 = 4385
        assertEquals(4385, HubcapFilters.relevanceScore(json("""{"name":"Fear & Hunger 2: Termina","manifest_size":2100000}"""), "fear"))
        // The Fear Within: 350 + 1500 - 55 + 120 = 1915 (sem prefixo)
        assertEquals(1915, HubcapFilters.relevanceScore(json("""{"name":"The Fear Within","manifest_size":2300000}"""), "fear"))
        // Match exato: 5000 + 2500 + 1500 + 350 - 0 + 0 = 9350
        assertEquals(9350, HubcapFilters.relevanceScore(json("""{"name":"Fear"}"""), "fear"))
        // Query vazia → 0; nome vazio → -100000
        assertEquals(0, HubcapFilters.relevanceScore(json("""{"name":"Fear & Hunger"}"""), "   "))
        assertEquals(-100000, HubcapFilters.relevanceScore(json("""{"name":""}"""), "fear"))
        // Prefixo de token (sem hit exato e sem " fear " como palavra): "fearful" → prefix 120
        // "Fearful" (len 7): 2500 (startswith) + 120 (prefixo de token) - 15 (len 7-4) = 2605
        assertEquals(2605, HubcapFilters.relevanceScore(json("""{"name":"Fearful"}"""), "fear"))
    }

    @Test
    fun `relevance uses normalized query tokens`() {
        // "resident evil" em "Resident Evil 4": prefixo 2500 + palavra 1500 + 2 tokens*350=700 - (15-13)*5=10
        assertEquals(4690, HubcapFilters.relevanceScore(json("""{"name":"Resident Evil 4"}"""), "resident evil"))
        // Query com pontuação é normalizada ("fear & hunger" → "fear hunger")
        // Match exato normalizado: 5000 + 2500 + 1500 + 2 tokens*350 = 9700
        assertEquals(
            9700,
            HubcapFilters.relevanceScore(json("""{"name":"Fear & Hunger"}"""), "fear hunger"),
        )
    }

    @Test
    fun `filterAndRank orders by score then name and hides blacklisted, media and unavailable`() {
        val raw = listOf(
            json("""{"game_id":1002300,"game_name":"Fear & Hunger","manifest_size":1400000}"""),
            json("""{"game_id":1292040,"game_name":"Fear & Hunger 2: Termina","manifest_size":2100000}"""),
            json("""{"game_id":1234567,"game_name":"Fear the Night","manifest_size":900000}"""),
            json("""{"game_id":1456780,"game_name":"Fear Unleashed","manifest_size":1700000}"""),
            json("""{"game_id":1456781,"game_name":"The Fear Within","manifest_size":2300000}"""),
            json("""{"game_id":1456782,"game_name":"Fear & Loathing","manifest_size":1100000}"""),
            json("""{"game_id":1234568,"game_name":"Fear & Hunger Soundtrack","manifest_size":250000,"is_soundtrack":true}"""),
            json("""{"game_id":1234569,"game_name":"Fear & Hunger Demo","manifest_size":800000,"is_demo":true}"""),
            json("""{"game_id":1234570,"game_name":"Fear & Hunger - OST","manifest_size":180000}"""),
            json("""{"game_id":1456785,"game_name":"Fear & Hunger Beta","manifest_size":1500000,"manifest_available":false}"""),
            json("""{"game_name":"Fear Without AppId","manifest_size":500000}"""),
        )
        val outcome = HubcapFilters.filterAndRankRaw(raw, "fear")
        assertEquals(
            listOf(
                "Fear & Hunger",
                "Fear & Loathing",
                "Fear Unleashed",
                "Fear the Night",
                "Fear & Hunger 2: Termina",
                "The Fear Within",
            ),
            outcome.games.map { it.name },
        )
        assertEquals(11, outcome.rawTotal)
        assertEquals(5, outcome.hiddenCount) // 3 blacklisted + 1 unavailable + 1 sem appid
        // Resultados sem AppID nunca aparecem
        assertTrue(outcome.games.none { it.name == "Fear Without AppId" })
    }

    @Test
    fun `includeHidden shows blacklisted and media variants but still drops entries without appid`() {
        val raw = listOf(
            json("""{"game_id":1,"name":"Fear & Hunger","manifest_size":1400000}"""),
            json("""{"game_id":2,"name":"Fear & Hunger Soundtrack","manifest_size":250000,"is_soundtrack":true}"""),
            json("""{"game_id":3,"name":"Fear & Hunger Beta","manifest_size":1500000,"manifest_available":false}"""),
            json("""{"game_id":4,"name":"Fear & Hunger (English)","manifest_size":1000}"""),
            json("""{"name":"Fear Without AppId","manifest_size":500000}"""),
        )
        val outcome = HubcapFilters.filterAndRankRaw(raw, "fear", includeHidden = true)
        assertEquals(4, outcome.games.size)
        assertEquals(listOf("Fear & Hunger", "Fear & Hunger Beta", "Fear & Hunger Soundtrack", "Fear & Hunger (English)").toSet(), outcome.games.map { it.name }.toSet())
        assertEquals(5, outcome.rawTotal)
        assertEquals(1, outcome.hiddenCount) // só o sem AppID
    }

    // ---- Dedupe -------------------------------------------------------------------------------

    @Test
    fun `dedupe by normalized name keeps the first ranked occurrence`() {
        val raw = listOf(
            json("""{"game_id":1,"game_name":"Fear & Hunger","manifest_size":1400000}"""),
            json("""{"game_id":2,"game_name":"fear hunger!","manifest_size":1400000}"""),
            json("""{"game_id":3,"game_name":"Fear & Hunger 2: Termina","manifest_size":2100000}"""),
        )
        val outcome = HubcapFilters.filterAndRankRaw(raw, "fear")
        assertEquals(2, outcome.games.size)
        assertEquals("1", outcome.games[0].appId)
        assertEquals("3", outcome.games[1].appId)
        assertEquals(3, outcome.rawTotal)
        assertEquals(1, outcome.hiddenCount)
    }

    @Test
    fun `dedupe is case and punctuation insensitive`() {
        val games = listOf(
            HubcapGame(appId = "1", name = "Fear & Hunger", manifestSize = 1_400_000),
            HubcapGame(appId = "2", name = "FEAR & HUNGER", manifestSize = 1_400_000),
            HubcapGame(appId = "3", name = "Fear  Hunger!!", manifestSize = 1_400_000),
        )
        val deduped = HubcapFilters.dedupeByName(games)
        assertEquals(1, deduped.size)
        assertEquals("1", deduped.first().appId)
    }

    @Test
    fun `empty names are dropped by dedupe`() {
        val games = listOf(
            HubcapGame(appId = "1", name = "   "),
            HubcapGame(appId = "2", name = "!!!"),
            HubcapGame(appId = "3", name = "Portal 2"),
        )
        assertEquals(listOf("3"), HubcapFilters.dedupeByName(games).map { it.appId })
    }

    // ---- Fixtures de resposta real/plausível --------------------------------------------------

    @Test
    fun `tolerant parsing of real-ish library payload`() {
        val raw = json(
            """
            {
              "game_id": 1002300,
              "game_name": "Fear & Hunger",
              "manifest_size": 1400000,
              "manifest_available": true,
              "is_dlc": false,
              "type": "game",
              "tags": ["RPG", "Horror"],
              "header_url": "https://cdn.example/header.jpg"
            }
            """.trimIndent(),
        )
        val game = HubcapFilters.parseGame(raw)
        assertEquals("1002300", game.appId)
        assertEquals("Fear & Hunger", game.name)
        assertEquals(1_400_000L, game.manifestSize)
        assertTrue(game.manifestAvailable)
        assertFalse(game.isDlc)
        assertEquals("game rpg horror", game.metaText)
        assertEquals("https://cdn.example/header.jpg", game.headerUrl)
        // Sem header_url → capa Steam padrão
        assertEquals(steamHeaderUrl("1002300"), HubcapFilters.parseGame(json("""{"appid":"1002300","name":"Fear & Hunger"}""")).headerUrl)
    }

    @Test
    fun `blacklist meta tokens check is substring based like the desktop`() {
        // "music" em "music" e também em "musical"; "video" em "videos"
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"X","tags":["musical"]}""")))
        assertTrue(HubcapFilters.isBlacklistedResult(json("""{"name":"X","type":"video"}""")))
        assertFalse(HubcapFilters.isBlacklistedResult(json("""{"name":"X","tags":["Action","Adventure"],"type":"game"}""")))
    }
}
