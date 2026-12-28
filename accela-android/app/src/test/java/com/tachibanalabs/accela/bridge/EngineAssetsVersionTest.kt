package com.tachibanalabs.accela.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineAssetsVersionTest {

    @Test
    fun readsTheBundledVersion() {
        assertEquals("1.1.0", EngineAssets.manifestVersion("""{"name":"accela-engine","version": "1.1.0"}"""))
        assertNull(EngineAssets.manifestVersion("{}"))
    }

    @Test
    fun olderExtractionIsReplacedOnlyWhenThereIsAPayload() {
        assertTrue(EngineAssets.isOutdated("1.0.0", "1.1.0"))
        assertTrue(EngineAssets.isOutdated(null, "1.1.0"))
        assertFalse(EngineAssets.isOutdated("1.1.0", "1.1.0"))
        assertFalse(EngineAssets.isOutdated("1.0.0", null))
    }
}
