package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleCleanerTest {
    @Test
    fun hidesHashtagsWithoutChangingWords() {
        assertEquals("Vacation Trip", TitleCleaner.cleanForDisplay("Vacation #summer #vlog Trip"))
        assertEquals("My Clip", TitleCleaner.cleanForDisplay("#trending My Clip"))
    }

    @Test
    fun formatsCameraTimestampsAsReadableDate() {
        val formatted = TitleCleaner.cleanForDisplay("VID_20251212_220906")
        assertTrue("Expected readable date, got: $formatted", formatted.contains("2025") && formatted.contains("Dec"))
        val plain = TitleCleaner.cleanForDisplay("20251212 220906")
        assertTrue("Expected readable date, got: $plain", plain.contains("2025") && plain.contains("12"))
    }

    @Test
    fun leavesRegularTitlesUnchanged() {
        assertEquals("Severance S01E02", TitleCleaner.cleanForDisplay("Severance S01E02"))
    }
}
