package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.WatchRules
import com.sunkensam.smoothplayer.data.WatchState
import com.sunkensam.smoothplayer.data.drive.DriveWatchSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchRulesTest {
    @Test
    fun marksWatchedAtNinetyPercentOrLastTwoMinutes() {
        assertTrue(WatchRules.isWatched(900_000L, 1_000_000L))
        // 890s of 1000s (16:40) has 110s (< 2 min) remaining -> watched by last-2-minutes rule
        assertTrue(WatchRules.isWatched(890_000L, 1_000_000L))
        // 850s of 1000s (85%, 2:30 remaining) -> NOT watched
        assertFalse(WatchRules.isWatched(850_000L, 1_000_000L))
        // 30-min episode, 1:50 left -> watched by last-2-minutes rule
        assertTrue(WatchRules.isWatched(28 * 60_000L + 10_000L, 30 * 60_000L))
        // Short 2-minute clip at 1:00 left (50%) should NOT be forced watched by 2-min rule
        assertFalse(WatchRules.isWatched(60_000L, 120_000L))
    }

    @Test
    fun mergesByNewestTimestampAndPreservesTombstones() {
        val local = mapOf(
            "a" to WatchState("a", positionMs = 100, updatedAtMs = 10, isDrive = true),
            "b" to WatchState("b", positionMs = 500, updatedAtMs = 30, isDrive = true),
            "c" to WatchState("c", deleted = true, updatedAtMs = 50, isDrive = true),
        )
        val remote = mapOf(
            "a" to WatchState("a", positionMs = 900, updatedAtMs = 20, isDrive = true),
            "b" to WatchState("b", positionMs = 100, updatedAtMs = 15, isDrive = true),
            "c" to WatchState("c", positionMs = 400, updatedAtMs = 40, isDrive = true),
            "d" to WatchState("d", positionMs = 700, watched = true, updatedAtMs = 25, isDrive = true),
        )
        val merged = WatchRules.merge(local, remote)
        assertEquals(900L, merged["a"]?.positionMs)
        assertEquals(500L, merged["b"]?.positionMs)
        assertTrue(merged["c"]?.deleted == true)
        assertTrue(merged["d"]?.watched == true)
    }

    @Test
    fun watchSyncJsonRoundTrips() {
        val original = mapOf(
            "f1" to WatchState("f1", positionMs = 1234L, durationMs = 5678L, watched = false, updatedAtMs = 999L, isDrive = true),
            "f2" to WatchState("f2", watched = true, updatedAtMs = 1000L, isDrive = true, deleted = true),
        )
        val encoded = DriveWatchSync.encodeJson(original)
        val decoded = DriveWatchSync.decodeJson(encoded)
        assertEquals(original, decoded)
    }
}
