package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import org.junit.Assert.assertNull
import org.junit.Test

class GameMediaPeekTest {
    @Test
    fun `peek answers from memory only`() {
        assertNull(GameMediaRepository.peek(null, AppLanguage.EN))
        assertNull(GameMediaRepository.peek("", AppLanguage.EN))
        assertNull(GameMediaRepository.peek("not-an-id", AppLanguage.PT_BR))
        assertNull(GameMediaRepository.peek("1002300", AppLanguage.EN))
        assertNull(CoverPaletteRepository.peek(null))
    }
}
