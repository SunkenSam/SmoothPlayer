package com.sunkensam.smoothplayer

import com.sunkensam.smoothplayer.data.drive.DownloadGroupMeta
import com.sunkensam.smoothplayer.data.drive.DownloadRecord
import com.sunkensam.smoothplayer.data.drive.DownloadState
import com.sunkensam.smoothplayer.data.drive.cleanDownloadTitle
import com.sunkensam.smoothplayer.data.drive.clubDownloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadGroupingTest {

    private fun done(
        id: String,
        name: String,
        groupKey: String = "",
        title: String = "",
        season: Int? = null,
        episode: Int? = null,
        isMovie: Boolean = false,
        updatedAt: Long = 100L,
        poster: String? = null,
        backdrop: String? = null,
    ) = DownloadRecord(
        fileId = id,
        name = name,
        state = DownloadState.DONE,
        localPath = "/tmp/$id.mkv",
        sizeBytes = 1000L,
        downloadedBytes = 1000L,
        updatedAtMs = updatedAt,
        groupKey = groupKey,
        groupTitle = title,
        season = season,
        episode = episode,
        posterPath = poster,
        backdropPath = backdrop,
        isMovie = isMovie,
    )

    @Test
    fun separatesSeasonsAndMovies() {
        val clubs = clubDownloads(
            listOf(
                done("a1", "Show.S01E02.mkv", "tv:1", "Show A", 1, 2, updatedAt = 10),
                done("a2", "Show.S01E01.mkv", "tv:1", "Show A", 1, 1, updatedAt = 20),
                done("a3", "Show.S02E01.mkv", "tv:1", "Show A", 2, 1, updatedAt = 30),
                done("m1", "Movie.2025.mkv", "mov:9", "My Movie", isMovie = true, updatedAt = 40),
            ),
        )
        assertEquals(3, clubs.size)
        assertEquals("My Movie", clubs[0].title)
        assertTrue(clubs[0].isMovie)
        assertEquals(2, clubs[1].season)
        assertEquals(1, clubs[2].season)
        // Episodes sorted by episode number inside Season 1
        assertEquals(listOf("a2", "a1"), clubs[2].items.map { it.record.fileId })
    }

    @Test
    fun unifiesLibraryAndFilenameParsedShowIntoOneCard() {
        val clubs = clubDownloads(
            listOf(
                done("lib1", "The.Office.S02E01.mkv", groupKey = "folder:office", title = "The Office", season = 2, episode = 1, poster = "/p.jpg"),
                done("fn2", "The.Office.S02E02.1080p.mkv"),
            ),
        )
        assertEquals(1, clubs.size)
        assertEquals("The Office", clubs[0].title)
        assertEquals(2, clubs[0].season)
        assertEquals("/p.jpg", clubs[0].posterPath)
        assertEquals(listOf("lib1", "fn2"), clubs[0].items.map { it.record.fileId })
    }

    @Test
    fun parsesNxNNAndMultiEpisodeFilenames() {
        val clubs = clubDownloads(
            listOf(
                done("e1", "Severance.1x03.mkv"),
                done("e2", "Severance.S01E01-E02.mkv"),
            ),
        )
        assertEquals(1, clubs.size)
        assertEquals("Severance", clubs[0].title)
        assertEquals(1, clubs[0].season)
        assertEquals("S01E01-E02", clubs[0].items[0].episodeLabel)
        assertEquals("S01E03", clubs[0].items[1].episodeLabel)
    }

    @Test
    fun libraryMetaBackfillsPosterBackdropAndSeason() {
        val rec = done("x1", "unknown_file.mkv")
        val clubs = clubDownloads(
            records = listOf(rec),
            libraryMeta = mapOf(
                "x1" to DownloadGroupMeta(
                    groupKey = "tv:42",
                    title = "Andor",
                    season = 1,
                    episode = 5,
                    posterPath = "/poster.jpg",
                    backdropPath = "/backdrop.jpg",
                ),
            ),
        )
        assertEquals(1, clubs.size)
        assertEquals("Andor", clubs[0].title)
        assertEquals("/poster.jpg", clubs[0].posterPath)
        assertEquals("/backdrop.jpg", clubs[0].backdropPath)
    }

    @Test
    fun cleanDownloadTitleNormalizesSeparators() {
        assertEquals("The Office", cleanDownloadTitle("The.Office_.mkv"))
        assertEquals("Dune Part Two", cleanDownloadTitle("Dune.Part.Two - "))
    }
}
