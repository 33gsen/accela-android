package com.tachibanalabs.accela.ui.state

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home lets go of a finished job when its game is deleted, and only of that one. */
class JobFolderTest {
    private val job = QueueJob(id = "1", fileName = "g.zip", displayName = "Game")
    private val folder = "/storage/emulated/0/Games/Game"

    @Test
    fun `a job knows its folder at every stage`() {
        assertTrue("done", job.copy(destination = folder).isAbout(folder))
        assertTrue("stopped halfway", job.copy(folder = folder).isAbout("$folder/"))
        assertTrue("an update", job.copy(destinationOverride = folder).isAbout(folder))
        assertTrue("the engine's name for it", job.copy(destination = "/sdcard/Games/Game").isAbout(folder))
    }

    @Test
    fun `another game, or a job that never got to a folder, is left alone`() {
        assertFalse(job.isAbout(folder))
        assertFalse(job.copy(destination = "$folder 2").isAbout(folder))
        assertFalse(job.copy(destination = "/storage/1A2B-3C4D/Games/Game").isAbout(folder))
    }
}
