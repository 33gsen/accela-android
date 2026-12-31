package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.ports.AndroidCopy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LibraryStatusTest {

    private val before = AppText.language

    @Before
    fun english() {
        AppText.setLanguageForTest(AppLanguage.EN)
    }

    @After
    fun restore() {
        AppText.setLanguageForTest(before)
    }

    private fun status(compatible: Boolean, ready: Boolean, work: LibraryWork? = null, fixable: Boolean = true) =
        LibraryStatus.of(LibraryGameUi(id = "g", name = "Game", path = "/g", goldberg = compatible, ready = ready, fixable = fixable), work)

    @Test
    fun missingCompatibilityWarnsEvenWhenTheFolderIsReady() {
        assertEquals(LibraryStatus.NO_COMPATIBILITY, status(compatible = false, ready = true))
        assertEquals(LibraryStatus.NO_COMPATIBILITY, status(compatible = false, ready = false))
    }

    @Test
    fun compatibleGamesFollowTheReadyFlag() {
        assertEquals(LibraryStatus.READY, status(compatible = true, ready = true))
        assertEquals(LibraryStatus.NOT_READY, status(compatible = true, ready = false))
    }

    @Test
    fun gamesWithNothingToFixAreNotMissingAnything() {
        assertEquals(LibraryStatus.READY, status(compatible = false, ready = true, fixable = false))
        assertEquals(LibraryStatus.NOT_READY, status(compatible = false, ready = false, fixable = false))
    }

    @Test
    fun workWinsOverEverythingAndSaysWhatItIs() {
        for (compatible in listOf(true, false)) for (ready in listOf(true, false)) {
            assertEquals(LibraryStatus.APPLYING, status(compatible, ready, LibraryWork.APPLYING_FIX))
            assertEquals(LibraryStatus.REMOVING, status(compatible, ready, LibraryWork.REMOVING_FIX))
            assertEquals(LibraryStatus.DELETING, status(compatible, ready, LibraryWork.DELETING))
        }
    }

    @Test
    fun labelsInBothLanguages() {
        assertEquals(
            listOf("Applying…", "Removing…", "Deleting…", "Downloading…", "Updating…", "Preparing…", "Cleaning up…", "Incomplete", "No compatibility", "One step left", "Ready", "Not ready yet"),
            LibraryStatus.entries.map { it.label },
        )
        assertEquals(LibraryFilter.NO_GOLDBERG.label, LibraryStatus.NO_COMPATIBILITY.label)

        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals(
            listOf("Aplicando…", "Removendo…", "Excluindo…", "Baixando…", "Atualizando…", "Preparando…", "Limpando…", "Incompleto", "Sem compatibilidade", "Falta um passo", "Pronto", "Ainda não está pronto"),
            LibraryStatus.entries.map { it.label },
        )
        assertEquals(LibraryFilter.NO_GOLDBERG.label, LibraryStatus.NO_COMPATIBILITY.label)
    }

    @Test
    fun detailLabelsInBothLanguages() {
        assertEquals(
            listOf("Applying…", "Removing…", "Deleting…", "Downloading…", "Updating…", "Preparing…", "Cleaning up…", "Incomplete download", "No compatibility", "One step left", "Ready to play", "Not ready yet"),
            LibraryStatus.entries.map { it.detailLabel },
        )

        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals(
            listOf("Aplicando…", "Removendo…", "Excluindo…", "Baixando…", "Atualizando…", "Preparando…", "Limpando…", "Download incompleto", "Sem compatibilidade", "Falta um passo", "Pronto para jogar", "Ainda não está pronto"),
            LibraryStatus.entries.map { it.detailLabel },
        )
    }

    @Test
    fun detailPageFollowsTheSamePrecedence() {
        assertEquals("Applying…", status(compatible = false, ready = true, work = LibraryWork.APPLYING_FIX).detailLabel)
        assertEquals("No compatibility", status(compatible = false, ready = true).detailLabel)
        assertEquals("Ready to play", status(compatible = true, ready = true).detailLabel)
        assertEquals("Not ready yet", status(compatible = true, ready = false).detailLabel)
    }

    @Test
    fun aRunningOrBrokenDownloadIsNeverReady() {
        val game = LibraryGameUi(id = "g", name = "Game", path = "/g", goldberg = true, ready = true)
        fun download(stage: LibraryDownload.Stage, update: Boolean = false, percent: Int? = null) =
            game.copy(download = LibraryDownload("/g", "Game", "1", stage, percent = percent, isUpdate = update))

        assertEquals(LibraryStatus.DOWNLOADING, LibraryStatus.of(download(LibraryDownload.Stage.DOWNLOADING), null))
        assertEquals(LibraryStatus.UPDATING, LibraryStatus.of(download(LibraryDownload.Stage.DOWNLOADING, update = true), null))
        assertEquals(LibraryStatus.PREPARING, LibraryStatus.of(download(LibraryDownload.Stage.PREPARING), null))
        assertEquals(LibraryStatus.CLEANING, LibraryStatus.of(download(LibraryDownload.Stage.CLEANING), null))
        assertEquals(LibraryStatus.INCOMPLETE, LibraryStatus.of(game.copy(unfinished = true), null))
        assertEquals("compatibility can wait", LibraryStatus.INCOMPLETE, LibraryStatus.of(game.copy(unfinished = true, goldberg = false), null))
    }

    @Test
    fun onlyADownloadShowsHowFarItIs() {
        val game = LibraryGameUi(id = "g", name = "Game", path = "/g", download = LibraryDownload("/g", "Game", "1", LibraryDownload.Stage.DOWNLOADING, percent = 42))
        assertEquals("Downloading… 42%", LibraryStatus.DOWNLOADING.labelFor(game))
        assertEquals("Preparing…", LibraryStatus.PREPARING.labelFor(game))
        assertEquals("Downloading…", LibraryStatus.DOWNLOADING.labelFor(game.copy(download = null)))
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("Atualizando… 42%", LibraryStatus.UPDATING.labelFor(game))
    }

    @Test
    fun `the button that opens a game always has its words`() {
        val game = LibraryGameUi(id = "g", name = "Game", path = "/g", goldberg = true, ready = true)
        assertTrue(openText(game, null).isNotBlank())
        assertTrue(openText(game, listOf("GameNative")).isNotBlank())
        assertTrue(openText(game.copy(android = AndroidCopy.UNFINISHED), null).isNotBlank())
    }
}
