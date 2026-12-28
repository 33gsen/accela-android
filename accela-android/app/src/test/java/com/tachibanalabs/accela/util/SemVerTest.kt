package com.tachibanalabs.accela.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {
    private fun v(text: String) = SemVer.parse(text)!!

    @Test
    fun `numbers compare as numbers and missing parts are zero`() {
        assertTrue(v("1.10.0") > v("1.9.9"))
        assertTrue(v("v1.6.1") > v("1.6.0"))
        assertEquals(0, v("1.6").compareTo(v("1.6.0")))
    }

    @Test
    fun `a pre-release comes before its release`() {
        assertTrue(v("1.3.0-prerelease") < v("1.3.0"))
        assertTrue(v("1.4.3-prerelease") > v("1.4.2"))
        assertEquals(0, v("1.6.0+7").compareTo(v("1.6.0")))
    }

    @Test
    fun `anything else is not a version`() {
        listOf(null, "", "nightly", "1.x", "1..2", "99999999999999").forEach { assertNull(it, SemVer.parse(it)) }
    }
}
