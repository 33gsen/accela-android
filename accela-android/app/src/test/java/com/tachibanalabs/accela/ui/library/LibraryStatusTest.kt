package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import org.junit.After
import org.junit.Assert.assertEquals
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

    private fun status(compatible: Boolean, ready: Boolean, busy: Boolean = false) =
        LibraryStatus.of(LibraryGameUi(id = "g", name = "Game", path = "/g", goldberg = compatible, ready = ready), busy)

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
    fun busyWinsOverEverything() {
        for (compatible in listOf(true, false)) for (ready in listOf(true, false)) {
            assertEquals(LibraryStatus.APPLYING, status(compatible, ready, busy = true))
        }
    }

    @Test
    fun labelsInBothLanguages() {
        assertEquals(
            listOf("Applying…", "No compatibility", "Ready", "Not ready yet"),
            LibraryStatus.entries.map { it.label },
        )
        assertEquals(LibraryFilter.NO_GOLDBERG.label, LibraryStatus.NO_COMPATIBILITY.label)

        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals(
            listOf("Aplicando…", "Sem compatibilidade", "Pronto", "Ainda não está pronto"),
            LibraryStatus.entries.map { it.label },
        )
        assertEquals(LibraryFilter.NO_GOLDBERG.label, LibraryStatus.NO_COMPATIBILITY.label)
    }

    @Test
    fun detailLabelsInBothLanguages() {
        assertEquals(
            listOf("Applying…", "No compatibility", "Ready to play", "Not ready yet"),
            LibraryStatus.entries.map { it.detailLabel },
        )

        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals(
            listOf("Aplicando…", "Sem compatibilidade", "Pronto para jogar", "Ainda não está pronto"),
            LibraryStatus.entries.map { it.detailLabel },
        )
    }

    @Test
    fun detailPageFollowsTheSamePrecedence() {
        assertEquals("Applying…", status(compatible = false, ready = true, busy = true).detailLabel)
        assertEquals("No compatibility", status(compatible = false, ready = true).detailLabel)
        assertEquals("Ready to play", status(compatible = true, ready = true).detailLabel)
        assertEquals("Not ready yet", status(compatible = true, ready = false).detailLabel)
    }
}
