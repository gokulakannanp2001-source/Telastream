package com.example

import com.example.data.model.MediaKind
import com.example.data.model.TelegramMediaItem
import com.example.util.CatalogEntry
import com.example.util.SeriesGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesGrouperTest {

    private fun makeVideo(
        id: Long,
        title: String,
        fileName: String,
        episodeTag: String? = null,
        matchedTitle: String? = null,
        year: Int? = null,
        partFileIds: List<Int> = emptyList(),
        resumeMs: Long = 0L
    ) = TelegramMediaItem(
        chatId = 1L,
        messageId = id,
        fileId = id.toInt(),
        uniqueFileId = "u_$id",
        title = title,
        fileName = fileName,
        mimeType = "video/x-matroska",
        mediaKind = MediaKind.VIDEO,
        durationSeconds = 3000,
        matchedTitle = matchedTitle,
        matchedYear = year,
        episodeTag = episodeTag,
        partFileIds = partFileIds,
        resumePositionMs = resumeMs
    )

    @Test
    fun groupsAndSortsEpisodesUnderSingleSeriesPoster() {
        val items = listOf(
            makeVideo(1, "Dark S01E03", "Dark.S01E03.1080p.mkv", "S01E03", "Dark", 2017),
            makeVideo(2, "Interstellar", "Interstellar.2014.4K.mkv", null, "Interstellar", 2014),
            makeVideo(3, "Dark S01E01", "Dark.S01E01.1080p.mkv", "S01E01", "Dark", 2017),
            makeVideo(4, "Dark S01E02", "Dark.S01E02.1080p.mkv", "S01E02", "Dark", 2017)
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(2, grouped.size)

        val series = grouped[0] as CatalogEntry.Series
        assertEquals("Dark", series.seriesTitle)
        assertEquals(3, series.episodeCount)
        assertEquals(listOf("S01E01", "S01E02", "S01E03"), series.episodes.map { it.episodeTag })
        assertEquals(listOf(1), series.seasons)

        val movie = grouped[1] as CatalogEntry.Movie
        assertEquals("Interstellar", movie.displayTitle)
    }

    @Test
    fun parsesEpisodeTagsFromFileNameWhenTagMissing() {
        val items = listOf(
            makeVideo(10, "Neon Signals Ep 2", "Neon.Signals.s01e02.720p.mkv"),
            makeVideo(11, "Neon Signals Ep 1", "Neon.Signals.S01E01.1080p.mkv")
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(1, grouped.size)
        val series = grouped[0] as CatalogEntry.Series
        assertEquals(listOf("S01E01", "S01E02"), series.episodes.map { it.episodeTag })
    }

    @Test
    fun sortsMultiSeasonEpisodesAndComputesSeasonsList() {
        val items = listOf(
            makeVideo(1, "Severance S02E01", "Severance.S02E01.mkv", "S02E01", "Severance"),
            makeVideo(2, "Severance S01E02", "Severance.S01E02.mkv", "S01E02", "Severance"),
            makeVideo(3, "Severance S01E01", "Severance.S01E01.mkv", "S01E01", "Severance")
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(1, grouped.size)
        val series = grouped[0] as CatalogEntry.Series
        assertEquals(listOf(1, 2), series.seasons)
        assertEquals(listOf("S01E01", "S01E02", "S02E01"), series.episodes.map { it.episodeTag })
    }

    @Test
    fun keepsSplitMoviesAndSingleEpisodesAsMovieEntries() {
        val items = listOf(
            makeVideo(1, "Dune Part Two", "Dune.Part.Two.2024.zip.001", null, "Dune Part Two", 2024, listOf(1, 2, 3)),
            makeVideo(2, "Solo Show S01E01", "Solo.Show.S01E01.mkv", "S01E01", "Solo Show", 2024)
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(2, grouped.size)
        assertTrue(grouped[0] is CatalogEntry.Movie)
        assertTrue(grouped[1] is CatalogEntry.Movie)
        assertEquals(3, grouped[0].representative.partFileIds.size)
        assertEquals("S01E01", grouped[1].representative.episodeTag)
    }

    @Test
    fun parseSeasonEpisodeHandlesAllSupportedFormats() {
        assertEquals(1 to 2, SeriesGrouper.parseSeasonEpisode("S01E02"))
        assertEquals(2 to 10, SeriesGrouper.parseSeasonEpisode("s02e10"))
        assertEquals(3 to 0, SeriesGrouper.parseSeasonEpisode("S03"))
        assertEquals(1 to 5, SeriesGrouper.parseSeasonEpisode("EP05"))
        assertEquals(Int.MAX_VALUE to Int.MAX_VALUE, SeriesGrouper.parseSeasonEpisode(null))
    }

    @Test
    fun groupsMultipleQualitiesOfSameMovieHighestFirst() {
        val items = listOf(
            makeVideo(1, "Blade Runner 2049", "Blade.Runner.2049.720p.mkv", null, "Blade Runner 2049", 2017)
                .copy(fileSizeBytes = 1_500_000_000L),
            makeVideo(2, "Blade Runner 2049", "Blade.Runner.2049.2160p.HEVC.mkv", null, "Blade Runner 2049", 2017)
                .copy(fileSizeBytes = 18_000_000_000L),
            makeVideo(3, "Blade Runner 2049", "Blade.Runner.2049.1080p.mkv", null, "Blade Runner 2049", 2017)
                .copy(fileSizeBytes = 4_000_000_000L)
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(1, grouped.size)
        val movie = grouped[0] as CatalogEntry.Movie
        assertTrue(movie.hasMultipleVersions)
        assertEquals(3, movie.versionCount)
        assertEquals(
            listOf("4K", "1080p", "720p"),
            movie.versions.map { SeriesGrouper.qualityLabel(it) }
        )
    }

    @Test
    fun keepsMoviesWithDifferentYearsSeparate() {
        val items = listOf(
            makeVideo(1, "Dune", "Dune.1984.1080p.mkv", null, "Dune", 1984),
            makeVideo(2, "Dune", "Dune.2021.4K.mkv", null, "Dune", 2021)
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(2, grouped.size)
        assertEquals(listOf(1984, 2021), grouped.map { it.year })
    }

    @Test
    fun groupsMultipleQualitiesOfSameEpisodeUnderSingleEpisodeRow() {
        val items = listOf(
            makeVideo(1, "Fallout S01E01", "Fallout.S01E01.720p.mkv", "S01E01", "Fallout", 2024),
            makeVideo(2, "Fallout S01E01", "Fallout.S01E01.4K.mkv", "S01E01", "Fallout", 2024),
            makeVideo(3, "Fallout S01E02", "Fallout.S01E02.1080p.mkv", "S01E02", "Fallout", 2024)
        )

        val grouped = SeriesGrouper.group(items)
        assertEquals(1, grouped.size)
        val series = grouped[0] as CatalogEntry.Series
        assertEquals(2, series.episodeCount)
        assertEquals(2, series.episodes.size)

        val ep1 = series.episodeGroups[0]
        assertEquals("S01E01", ep1.badge)
        assertTrue(ep1.hasMultipleVersions)
        assertEquals(listOf("4K", "720p"), ep1.versions.map { SeriesGrouper.qualityLabel(it) })

        val ep2 = series.episodeGroups[1]
        assertEquals("S01E02", ep2.badge)
        assertEquals(1, ep2.versions.size)
        assertEquals("1080p", SeriesGrouper.qualityLabel(ep2.primary))
    }

    @Test
    fun qualityLabelInfersResolutionFromFileNameWhenHeightMissing() {
        val uhd = makeVideo(1, "Show", "Show.2160p.WEB-DL.mkv").copy(height = 0)
        val fhd = makeVideo(2, "Show", "Show.1080p.BluRay.mp4").copy(height = 0)
        val hd = makeVideo(3, "Show", "Show.720p.HDTV.mkv").copy(height = 0)
        val sd = makeVideo(4, "Show", "Show.480p.mp4").copy(height = 0)
        val fallback = makeVideo(5, "Show", "Show.raw.mkv").copy(height = 0)

        assertEquals("4K", SeriesGrouper.qualityLabel(uhd))
        assertEquals("1080p", SeriesGrouper.qualityLabel(fhd))
        assertEquals("720p", SeriesGrouper.qualityLabel(hd))
        assertEquals("480p", SeriesGrouper.qualityLabel(sd))
        assertEquals("MKV", SeriesGrouper.qualityLabel(fallback))
    }
}
