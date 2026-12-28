package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.bridge.PartialGameCleanup
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.LibraryInstallIndex
import com.tachibanalabs.accela.ui.state.LibrarySummary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * "In library" must mean *installed and listed by the Library*, never "manifest zip saved"
 * (phone bug: engine extraction failed → result still said "In library" → empty Library).
 */
class LibraryInstallStateTest {

    private lateinit var root: File

    @Before
    fun setUp() {
        AppText.setLanguageForTest(AppLanguage.EN)
        root = Files.createTempDirectory("accela-install-test").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun write(path: String, content: String = "x"): File =
        File(root, path).apply { parentFile?.mkdirs(); writeText(content) }

    private fun result(appId: String, name: String, downloaded: Boolean = false) =
        HubcapResult(appId = appId, name = name, sizeLabel = "1.32 MB", headerUrl = "", downloaded = downloaded)

    // --- pure mapping ---------------------------------------------------------------------------

    @Test
    fun manifestCachedButNotInstalledIsNotInLibrary() {
        // The old code set downloaded=true when the zip was saved; the index must reset it.
        val stale = listOf(result("1002300", "Fear & Hunger", downloaded = true))
        val marked = LibraryInstallIndex.mark(stale, LibrarySummary())
        assertFalse(marked.single().downloaded)
    }

    @Test
    fun installedByAppIdOrByFolderName() {
        val lib = LibrarySummary(
            installedAppIds = setOf("367520"),
            installedNameKeys = setOf(LibraryInstallIndex.nameKey("Fear & Hunger")),
        )
        val marked = LibraryInstallIndex.mark(
            listOf(
                result("367520", "Hollow Knight"), // by AppID
                result("1002300", "Fear & Hunger"), // by name (pre-existing folder, no meta)
                result("413150", "Stardew Valley"), // not installed
            ),
            lib,
        )
        assertEquals(listOf(true, true, false), marked.map { it.downloaded })
    }

    @Test
    fun nameKeyIgnoresCaseAndPunctuation() {
        assertEquals(LibraryInstallIndex.nameKey("Fear & Hunger"), LibraryInstallIndex.nameKey("fear_hunger"))
        assertEquals(LibraryInstallIndex.nameKey("Fear & Hunger"), LibraryInstallIndex.nameKey("FEAR HUNGER"))
        assertEquals("", LibraryInstallIndex.nameKey("  &&  "))
        assertFalse(LibraryInstallIndex.isInstalled(null, "&&", LibrarySummary(installedNameKeys = setOf(""))))
    }

    @Test
    fun unchangedResultsKeepIdentity() {
        val r = result("1", "A")
        assertSame(r, LibraryInstallIndex.mark(listOf(r), LibrarySummary()).single())
    }

    // --- scan → summary → mapping (same scanner the Library uses) -------------------------------

    @Test
    fun summaryFromScanCoversMetaGamesAndPreExistingGamesWithoutMeta() {
        write("Hollow Knight/.accela/meta.json", """{"appid":"367520","name":"Hollow Knight"}""")
        write("Hollow Knight/game.exe")
        write("Fear & Hunger/Game.exe") // pre-existing (Thor), no meta, no AppID
        val summary = GameLibraryScanner.scan(root).toLibrarySummary()

        assertEquals(2, summary.count)
        assertTrue("367520" in summary.installedAppIds)
        val marked = LibraryInstallIndex.mark(
            listOf(result("367520", "Hollow Knight"), result("1002300", "Fear & Hunger"), result("9", "Other")),
            summary,
        )
        assertEquals(listOf(true, true, false), marked.map { it.downloaded })
    }

    @Test
    fun failedJobWithNoFolderIsNotInLibrary_thenSuccessIs() {
        // Failure before the engine created anything (phone: extraction failed).
        val before = GameLibraryScanner.scan(root).toLibrarySummary()
        assertFalse(LibraryInstallIndex.isInstalled("1002300", "Fear & Hunger", before))

        // Successful job: folder + meta written by the bridge.
        write("Fear & Hunger/.accela/meta.json", """{"appid":"1002300","name":"Fear & Hunger"}""")
        write("Fear & Hunger/Game.exe")
        val after = GameLibraryScanner.scan(root).toLibrarySummary()
        assertTrue(LibraryInstallIndex.isInstalled("1002300", "Fear & Hunger", after))

        // Deleted in the Library → no longer installed.
        File(root, "Fear & Hunger").deleteRecursively()
        val deleted = GameLibraryScanner.scan(root).toLibrarySummary()
        assertFalse(LibraryInstallIndex.isInstalled("1002300", "Fear & Hunger", deleted))
    }

    // --- partial folder cleanup guard -----------------------------------------------------------

    @Test
    fun partialFolderCleanupGuard() {
        val partial = File(root, "Fear & Hunger").apply { mkdirs() }
        File(partial, "depot_1002301.chunk").writeText("half")
        assertTrue(PartialGameCleanup.isSafeToRemove(partial, root))

        // Never the root, never outside it, never nested, never hidden, never a finished game.
        assertFalse(PartialGameCleanup.isSafeToRemove(root, root))
        assertFalse(PartialGameCleanup.isSafeToRemove(root.parentFile, root))
        assertFalse(PartialGameCleanup.isSafeToRemove(File(partial, "sub").apply { mkdirs() }, root))
        assertFalse(PartialGameCleanup.isSafeToRemove(File(root, ".accela").apply { mkdirs() }, root))
        assertFalse(PartialGameCleanup.isSafeToRemove(File(root, "../elsewhere"), root))
        write("Done Game/.accela/meta.json", "{}")
        assertFalse(PartialGameCleanup.isSafeToRemove(File(root, "Done Game"), root))
    }
}
