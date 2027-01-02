package com.tachibanalabs.accela.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteamStoreCodecTest {

    private val names = SteamStoreCodec.tagNames(
        """{"response":{"tags":[{"tagid":4604,"name":"Dark Fantasy"},{"tagid":12095,"name":"Sexual Content"},{"tagid":122,"name":"RPG"},{"tagid":1667,"name":"Horror"},{"tagid":492,"name":"Indie"},{"name":"broken"}]}}""",
    )

    private fun answer(item: String) = """{"response":{"store_items":[$item]}}"""

    @Test
    fun `the first genres are shown and content warnings are not`() {
        val item = SteamStoreCodec.item(answer("""{"appid":10,"tags":[{"tagid":4604},{"tagid":12095},{"tagid":122},{"tagid":999},{"tagid":1667},{"tagid":492}]}"""), "10", names)
        assertEquals(listOf("Dark Fantasy", "RPG", "Horror"), item?.tags)
    }

    @Test
    fun `the standing cover is built from the store's own address`() {
        val item = SteamStoreCodec.item(answer("""{"appid":10,"assets":{"asset_url_format":"steam/apps/10/${'$'}{FILENAME}?t=5","library_capsule":"abc/library_capsule.jpg"}}"""), "10", names)
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/10/abc/library_capsule.jpg?t=5", item?.posterUrl)
        assertEquals(emptyList<String>(), item?.tags)
    }

    @Test
    fun `the cover Steam makes up by itself is not used`() {
        val item = SteamStoreCodec.item(answer("""{"appid":10,"assets":{"asset_url_format":"steam/apps/10/${'$'}{FILENAME}?t=5","library_capsule":"portrait.png"}}"""), "10", names)
        assertNull(item?.posterUrl)
    }

    @Test
    fun `no cover, another game or a broken answer invent nothing`() {
        assertNull(SteamStoreCodec.item(answer("""{"appid":10,"assets":{"asset_url_format":"x"}}"""), "10", names)?.posterUrl)
        assertNull(SteamStoreCodec.item(answer("""{"appid":11}"""), "10", names))
        assertNull(SteamStoreCodec.item("<html>", "10", names))
        assertEquals(emptyMap<Int, String>(), SteamStoreCodec.tagNames("{}"))
    }

    @Test
    fun `names come along, and what left the store has no entry`() {
        val items = SteamStoreCodec.items(answer("""{"appid":10,"name":"Pack"},{"id":11,"appid":0,"name":""}"""), names)
        assertEquals(mapOf("10" to "Pack"), items.mapValues { it.value.name })
    }

    @Test
    fun `a list gives games with art, tags in both languages and nothing for adults`() {
        val portuguese = mapOf(122 to "RPG", 1667 to "Terror")
        val art = """"assets":{"asset_url_format":"steam/apps/1/${'$'}{FILENAME}?t=5","header":"header.jpg","library_capsule":"abc/library_600x900.jpg","library_hero":"library_hero.jpg"}"""
        val body = answer(
            """{"appid":1,"name":"Fear","tags":[{"tagid":1667},{"tagid":4604}],$art},{"appid":2,"name":"Adult","content_descriptorids":[1,3],$art},{"appid":3,"name":"No art"}""",
        )
        val game = SteamStoreCodec.games(body, names, portuguese).single()
        assertEquals("1", game.appId)
        assertEquals(listOf("Horror" to "Terror", "Dark Fantasy" to "Dark Fantasy"), game.tags.map { it.en to it.pt })
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1/library_hero.jpg?t=5", game.heroUrl)
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1/abc/library_600x900.jpg?t=5", game.posterUrl)
    }

    @Test
    fun `the full size art wins over the small one`() {
        val art = """"assets":{"asset_url_format":"steam/apps/1/${'$'}{FILENAME}","header":"header.jpg","header_2x":"header_2x.jpg","library_capsule":"library_600x900.jpg","library_capsule_2x":"library_600x900_2x.jpg","library_hero":"library_hero.jpg","library_hero_2x":"library_hero_2x.jpg","main_capsule":"capsule_616x353.jpg","main_capsule_2x":"capsule_616x353_2x.jpg"}"""
        val game = SteamStoreCodec.games(answer("""{"appid":1,"name":"Fear","tags":[{"tagid":1667}],$art}"""), names, names).single()
        assertEquals(listOf("header_2x.jpg", "library_600x900_2x.jpg", "library_hero_2x.jpg", "capsule_616x353_2x.jpg"), listOf(game.headerUrl, game.posterUrl, game.heroUrl, game.sceneUrl).map { it?.substringAfterLast('/') })
    }
}
