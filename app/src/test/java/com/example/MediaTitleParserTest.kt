package com.example

import com.example.util.MediaTitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTitleParserTest {

    @Test
    fun `parses movie release filename with year and codec tags`() {
        val parsed = MediaTitleParser.parse(
            title = "Goodfellas (1990) REMASTERED 1080p BluRay HEVC x265 English AC3 5.1 - MeGUiL.mkv",
            fileName = "Goodfellas (1990) REMASTERED 1080p BluRay HEVC x265 English AC3 5.1 - MeGUiL.mkv"
        )
        assertNotNull(parsed)
        assertEquals("Goodfellas", parsed!!.cleanTitle)
        assertEquals(1990, parsed.year)
        assertFalse(parsed.isSeries)
        assertNull(parsed.episodeTag)
    }

    @Test
    fun `parses dotted tv series filename with season and episode`() {
        val parsed = MediaTitleParser.parse(
            title = "Breaking.Bad.S01E05.1080p.WEB-DL.x264-GROUP.mkv",
            fileName = "Breaking.Bad.S01E05.1080p.WEB-DL.x264-GROUP.mkv"
        )
        assertNotNull(parsed)
        assertEquals("Breaking Bad", parsed!!.cleanTitle)
        assertTrue(parsed.isSeries)
        assertEquals("S01E05", parsed.episodeTag)
    }

    @Test
    fun `parses bracketed channel prefix and multi word movie title`() {
        val parsed = MediaTitleParser.parse(
            title = "@CinemaVault",
            fileName = "[CV] Dune.Part.Two.2024.2160p.HDR10.DDP5.1.mkv"
        )
        assertNotNull(parsed)
        assertEquals("Dune Part Two", parsed!!.cleanTitle)
        assertEquals(2024, parsed.year)
        assertFalse(parsed.isSeries)
    }

    @Test
    fun `preserves numeric year titles like 1917`() {
        val parsed = MediaTitleParser.parse(
            title = "1917 (2019) 1080p BluRay x265.mkv",
            fileName = "1917 (2019) 1080p BluRay x265.mkv"
        )
        assertNotNull(parsed)
        assertEquals("1917", parsed!!.cleanTitle)
        assertEquals(2019, parsed.year)
    }
}
