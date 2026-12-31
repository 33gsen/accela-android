package com.tachibanalabs.accela.data.discover

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiscoverRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var now = 1_000_000_000L
    private var answer: List<DiscoverGame>? = listOf(game("1"))
    private var asked = 0

    private fun game(id: String) = DiscoverGame(id, "Game $id", listOf(DiscoverTag(122, "RPG", "RPG")), headerUrl = "h")
    private fun repository() = DiscoverRepository(File(tmp.root, "x/discover.json"), source = { asked++; answer }, clock = { now })

    @Test
    fun `the list is asked again after some hours, never before`() = runBlocking {
        val repository = repository()
        assertEquals(listOf(game("1")), repository.games())
        answer = listOf(game("2"))
        assertEquals(listOf(game("1")), repository.games())
        assertEquals(1, asked)
        now += DiscoverRepository.TTL_MS
        assertEquals(listOf(game("2")), repository.games())
        // The next start of the app has them without the network.
        assertEquals(listOf(game("2")), repository().cached())
        assertEquals(2, asked)
    }

    @Test
    fun `offline the last list stays, and Steam is not asked at every visit`() = runBlocking {
        val repository = repository()
        repository.games()
        now += DiscoverRepository.TTL_MS
        answer = null
        assertEquals(listOf(game("1")), repository.games())
        repository.games()
        assertEquals(2, asked)
        now += DiscoverRepository.RETRY_MS
        answer = listOf(game("3"))
        assertEquals(listOf(game("3")), repository.games())
    }

    @Test
    fun `a broken file is a missing file`() = runBlocking {
        File(tmp.root, "x").mkdirs()
        File(tmp.root, "x/discover.json").writeText("{")
        assertEquals(emptyList<DiscoverGame>(), repository().cached())
    }
}
