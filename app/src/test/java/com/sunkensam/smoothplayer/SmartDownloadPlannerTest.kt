package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.drive.SmartDownloadPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDownloadPlannerTest {
    @Test
    fun picksNextFiveSkippingWatchedAndExisting() {
        val all = (1..12).map { "e$it" }
        val watched = setOf("e1", "e2", "e4")
        val existing = setOf("e3", "e6")
        val picked = SmartDownloadPlanner.pickNextEpisodes(all, watched, existing, limit = 5)
        assertEquals(listOf("e5", "e7", "e8", "e9", "e10"), picked)
    }

    @Test
    fun enforcesOneGbFreeSpaceBuffer() {
        val gb = SmartDownloadPlanner.MIN_FREE_BYTES_BUFFER
        assertTrue(SmartDownloadPlanner.canFitDownload(totalBytesToDownload = 500_000_000L, availableBytes = gb + 500_000_000L))
        assertFalse(SmartDownloadPlanner.canFitDownload(totalBytesToDownload = 500_000_000L, availableBytes = gb + 100_000_000L))
    }

    @Test
    fun protectsManualAndKeepFilesFromAutoDelete() {
        val managed = setOf("e1", "e2")
        val keep = setOf("e2")
        assertTrue(SmartDownloadPlanner.shouldAutoDelete("e1", managed, keep, nextQueuedSuccessfully = true))
        assertFalse(SmartDownloadPlanner.shouldAutoDelete("e1", managed, keep, nextQueuedSuccessfully = false))
        assertFalse(SmartDownloadPlanner.shouldAutoDelete("e2", managed, keep, nextQueuedSuccessfully = true))
        assertFalse(SmartDownloadPlanner.shouldAutoDelete("manual", managed, keep, nextQueuedSuccessfully = true))
    }
}
