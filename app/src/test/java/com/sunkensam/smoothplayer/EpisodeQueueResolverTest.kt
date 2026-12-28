package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.DriveFileItem
import com.sunkensam.smoothplayer.data.drive.EpisodeQueueResolver
import com.sunkensam.smoothplayer.data.drive.EpisodeSlot
import com.sunkensam.smoothplayer.data.drive.MovieLibraryGroup
import com.sunkensam.smoothplayer.data.drive.ShowTitleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeQueueResolverTest {

    private fun f(id: String, name: String, height: Int = 1080) = DriveFileItem(
        fileId = id, name = name, mime = "video/x-matroska", height = height,
    )

    private fun dl(id: String, name: String = "$id.mkv", title: String = "", season: Int? = null, ep: Int? = null) =
        DownloadRecord(
            fileId = id, name = name, state = DownloadState.DONE,
            localPath = "/tmp/$id.mkv", sizeBytes = 100L, downloadedBytes = 100L,
            groupTitle = title, season = season, episode = ep,
        )

    private fun show(
        seasons: Map<Int, List<EpisodeSlot>>,
    ) = ShowTitleGroup(
        groupKey = "show:office",
        displayTitle = "The Office",
        branch = "TV",
        seasons = seasons,
    )

    @Test
    fun queuesSeasonRolloverAndSkipsSpecials() {
        val g = show(
            mapOf(
                0 to listOf(EpisodeSlot(0, 1, "sp1")),
                1 to listOf(EpisodeSlot(1, 1, "s1e1"), EpisodeSlot(1, 2, "s1e2")),
                2 to listOf(EpisodeSlot(2, 1, "s2e1")),
            ),
        )
        val files = listOf(f("sp1", "sp1.mkv"), f("s1e1", "S01E01.mkv"), f("s1e2", "S01E02.mkv"), f("s2e1", "S02E01.mkv"))
            .associateBy { it.fileId }
        val q = EpisodeQueueResolver.resolve("s1e1", listOf(g), files, emptyMap())
        assertEquals(listOf("s1e1", "s1e2", "s2e1"), q.fileIds)
        assertEquals("s2e1", q.nextAfter("s1e2")?.fileId)
    }

    @Test
    fun includesSpecialsWhenStartedInSeasonZero() {
        val g = show(mapOf(0 to listOf(EpisodeSlot(0, 1, "sp1"), EpisodeSlot(0, 2, "sp2")), 1 to listOf(EpisodeSlot(1, 1, "s1e1"))))
        val files = listOf(f("sp1", "sp1.mkv"), f("sp2", "sp2.mkv"), f("s1e1", "s1e1.mkv")).associateBy { it.fileId }
        val q = EpisodeQueueResolver.resolve("sp1", listOf(g), files, emptyMap())
        assertEquals(listOf("sp1", "sp2", "s1e1"), q.fileIds)
    }

    @Test
    fun prefersDownloadedThenMatchingQualityVariant() {
        val g = show(
            mapOf(
                1 to listOf(
                    EpisodeSlot(1, 1, "e1_1080", variantFileIds = listOf("e1_720")),
                    EpisodeSlot(1, 2, "e2_1080", variantFileIds = listOf("e2_720")),
                    EpisodeSlot(1, 3, "e3_1080", variantFileIds = listOf("e3_720")),
                ),
            ),
        )
        val files = listOf(
            f("e1_1080", "E1.1080p.mkv", 1080), f("e1_720", "E1.720p.mkv", 720),
            f("e2_1080", "E2.1080p.mkv", 1080), f("e2_720", "E2.720p.mkv", 720),
            f("e3_1080", "E3.1080p.mkv", 1080), f("e3_720", "E3.720p.mkv", 720),
        ).associateBy { it.fileId }
        // e2_1080 is downloaded -> pick e2_1080 even when watching e1_720!
        // e3 has no download -> match current quality (720p)!
        val q = EpisodeQueueResolver.resolve("e1_720", listOf(g), files, mapOf("e2_1080" to dl("e2_1080")))
        assertEquals(listOf("e1_720", "e2_1080", "e3_720"), q.fileIds)
    }

    @Test
    fun offlineModeSkipsUndownloadedAndCountsThem() {
        val g = show(
            mapOf(
                1 to listOf(
                    EpisodeSlot(1, 1, "e1"),
                    EpisodeSlot(1, 2, "e2"),
                    EpisodeSlot(1, 3, "e3"),
                ),
            ),
        )
        val files = listOf(f("e1", "e1.mkv"), f("e2", "e2.mkv"), f("e3", "e3.mkv")).associateBy { it.fileId }
        val q = EpisodeQueueResolver.resolve(
            "e1", listOf(g), files,
            mapOf("e1" to dl("e1"), "e3" to dl("e3")),
            offlineOnly = true,
        )
        assertEquals(listOf("e1", "e3"), q.fileIds)
        assertEquals(1, q.skippedOfflineCount)
    }

    @Test
    fun doubleEpisodeLabelAndMovieParts() {
        val g = show(mapOf(1 to listOf(EpisodeSlot(1, 1, "d1"), EpisodeSlot(1, 3, "e3"))))
        val files = listOf(f("d1", "Show.S01E01-E02.mkv"), f("e3", "Show.S01E03.mkv")).associateBy { it.fileId }
        val q = EpisodeQueueResolver.resolve("d1", listOf(g), files, emptyMap())
        assertEquals("S01E01-E02", q.items[0].episodeLabel)
        assertEquals(2, q.items.size)

        val singleMovie = MovieLibraryGroup(groupKey = "m1", displayTitle = "Solo Movie", branch = "Movies", fileIdsInPlayOrder = listOf("mv1"))
        assertTrue(EpisodeQueueResolver.resolve("mv1", listOf(singleMovie), emptyMap(), emptyMap()).items.isEmpty())

        val twoPart = MovieLibraryGroup(groupKey = "m2", displayTitle = "Epic", branch = "Movies", fileIdsInPlayOrder = listOf("p1", "p2"))
        assertEquals(listOf("p1", "p2"), EpisodeQueueResolver.resolve("p1", listOf(twoPart), emptyMap(), emptyMap()).fileIds)
    }

    @Test
    fun fallsBackToDownloadRecordsWhenLibraryEmpty() {
        val dls = mapOf(
            "d1" to dl("d1", "Show.S01E01.mkv", "Show", 1, 1),
            "d2" to dl("d2", "Show.S01E02.mkv", "Show", 1, 2),
        )
        val q = EpisodeQueueResolver.resolve("d1", emptyList(), emptyMap(), dls)
        assertEquals(listOf("d1", "d2"), q.fileIds)
    }
}
