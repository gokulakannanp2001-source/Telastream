package com.example.util

import java.util.Locale

data class ParsedMediaQuery(
    val cleanTitle: String,
    val year: Int? = null,
    val isSeries: Boolean = false,
    val episodeTag: String? = null
) {
    val cacheKey: String
        get() {
            val normalized = cleanTitle.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
            return "${normalized}_${year ?: 0}_${if (isSeries) "tv" else "movie"}"
        }
}

object MediaTitleParser {

    private val videoExtensionsRegex = Regex(
        "\\.(mp4|mkv|webm|mov|avi|m4v|ts|flv|mpg|mpeg|wmv|mp3|flac|m4a|aac|ogg|opus|wav)$",
        RegexOption.IGNORE_CASE
    )
    private val bracketTagRegex = Regex("\\[[^\\]]*\\]|\\{[^\\}]*\\}")
    private val handleOrUrlRegex = Regex("(https?://\\S+|@[A-Za-z0-9_]+|t\\.me/\\S+)", RegexOption.IGNORE_CASE)
    private val genericFileRegex = Regex("^(video|audio|media|document|telegram|vid|img|mov|clip)[_\\-\\s]*\\d*$", RegexOption.IGNORE_CASE)

    private val seriesEpisodeRegex = Regex(
        "(?i)\\b(?:s(\\d{1,2})[.\\s_-]*e(\\d{1,3})|(\\d{1,2})x(\\d{1,3})|season[.\\s_-]*(\\d{1,2})(?:[.\\s_-]*episode[.\\s_-]*(\\d{1,3}))?)\\b"
    )
    private val episodeOnlyRegex = Regex("(?i)\\b(?:ep|episode)[.\\s_-]*(\\d{1,3})\\b")

    private val yearRegex = Regex("\\b(19[2-9]\\d|20[0-3]\\d)\\b")

    private val noiseSplitRegex = Regex(
        "(?i)\\b(2160p|1080p|720p|480p|360p|4k|uhd|hdr10\\+?|hdr|dv|dolby[.\\s_-]*vision|" +
            "remastered|extended|unrated|theatrical|directors[.\\s_-]*cut|imax|" +
            "bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|web|hdrip|dvdrip|hdtv|hdts|cam|ts|" +
            "hevc|x265|h265|x264|h264|avc|av1|xvid|divx|10bit|8bit|" +
            "ac3|eac3|ddp?5\\.?1|dd5\\.?1|dd2\\.?0|dts(?:-hd)?|truehd|atmos|aac|flac|mp3|5\\.1|7\\.1|" +
            "english|eng|hindi|hin|tamil|tam|telugu|tel|malayalam|mal|kannada|kan|korean|kor|japanese|jap|" +
            "spanish|french|dual[.\\s_-]*audio|multi[.\\s_-]*audio|esub|esubs|msub|hardsub|proper|repack)\\b"
    )

    fun parse(title: String, fileName: String, caption: String = ""): ParsedMediaQuery? {
        val candidates = buildList {
            if (fileName.isNotBlank()) add(parseSingle(fileName))
            if (title.isNotBlank() && title != fileName) add(parseSingle(title))
            val firstCaptionLine = caption.lineSequence().firstOrNull()?.trim().orEmpty()
            if (firstCaptionLine.isNotBlank() && firstCaptionLine != title && firstCaptionLine != fileName) {
                add(parseSingle(firstCaptionLine))
            }
        }.filterNotNull()

        if (candidates.isEmpty()) return null

        return candidates.maxByOrNull { candidate ->
            var score = 0
            if (candidate.year != null) score += 40
            if (candidate.isSeries) score += 30
            if (candidate.cleanTitle.length in 3..60) score += 20
            if (candidate.cleanTitle.split(' ').size in 1..6) score += 10
            score
        }
    }

    fun parseSingle(rawInput: String): ParsedMediaQuery? {
        var text = rawInput.trim()
        if (text.isBlank()) return null

        text = text.replace(videoExtensionsRegex, "")
        text = text.replace(handleOrUrlRegex, " ")
        text = text.replace(bracketTagRegex, " ")

        // Detect series markers first so we can capture season/episode and cut trailing release clutter
        var isSeries = false
        var episodeTag: String? = null
        var cutIndex = text.length

        val seriesMatch = seriesEpisodeRegex.find(text)
        if (seriesMatch != null) {
            isSeries = true
            val s1 = seriesMatch.groupValues[1].toIntOrNull()
            val e1 = seriesMatch.groupValues[2].toIntOrNull()
            val s2 = seriesMatch.groupValues[3].toIntOrNull()
            val e2 = seriesMatch.groupValues[4].toIntOrNull()
            val s3 = seriesMatch.groupValues[5].toIntOrNull()
            val e3 = seriesMatch.groupValues[6].toIntOrNull()

            val season = s1 ?: s2 ?: s3
            val episode = e1 ?: e2 ?: e3
            episodeTag = when {
                season != null && episode != null -> "S%02dE%02d".format(Locale.US, season, episode)
                season != null -> "S%02d".format(Locale.US, season)
                else -> null
            }
            if (seriesMatch.range.first > 0) {
                cutIndex = minOf(cutIndex, seriesMatch.range.first)
            }
        } else {
            val epMatch = episodeOnlyRegex.find(text)
            if (epMatch != null && epMatch.range.first > 0) {
                isSeries = true
                epMatch.groupValues[1].toIntOrNull()?.let { ep ->
                    episodeTag = "EP%02d".format(Locale.US, ep)
                }
                cutIndex = minOf(cutIndex, epMatch.range.first)
            }
        }

        // Look for release year (skip index 0 in case movie title starts with a year like "1917" or "2012")
        var year: Int? = null
        val yearMatches = yearRegex.findAll(text).toList()
        val chosenYearMatch = yearMatches.lastOrNull { it.range.first > 0 }
        if (chosenYearMatch != null) {
            // Check if the character before was '(' or space/dot/separator
            val yStart = chosenYearMatch.range.first
            val prefixUpToYear = text.substring(0, yStart).trim(' ', '.', '_', '-', '(')
            if (prefixUpToYear.length >= 2) {
                year = chosenYearMatch.groupValues[1].toIntOrNull()
                val parenBefore = yStart > 0 && text[yStart - 1] == '('
                cutIndex = minOf(cutIndex, if (parenBefore) yStart - 1 else yStart)
            }
        }

        val noiseMatch = noiseSplitRegex.find(text)
        if (noiseMatch != null && noiseMatch.range.first > 1) {
            cutIndex = minOf(cutIndex, noiseMatch.range.first)
        }

        var cleaned = text.substring(0, cutIndex)
        cleaned = cleaned
            .replace('.', ' ')
            .replace('_', ' ')
            .replace('(', ' ')
            .replace(')', ' ')
            .replace('[', ' ')
            .replace(']', ' ')
            .replace(Regex("\\s+-\\s*$"), "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', ':', '|', ',')

        if (cleaned.length < 2 || genericFileRegex.matches(cleaned)) {
            return null
        }

        return ParsedMediaQuery(
            cleanTitle = cleaned,
            year = year,
            isSeries = isSeries,
            episodeTag = episodeTag
        )
    }

    data class SplitPartInfo(
        val baseTitle: String,
        val partNumber: Int,
        val extension: String
    )

    fun parseSplitPart(fileName: String): SplitPartInfo? {
        val regex001 = Regex("^(.*?)[._-](\\d{3})$", RegexOption.IGNORE_CASE)
        val regexPart = Regex("^(.*?)[._-]part[._-]?(\\d+)[._-]?(.*?)$", RegexOption.IGNORE_CASE)
        val regexZ = Regex("^(.*?)[._-][zr](\\d{2})$", RegexOption.IGNORE_CASE)

        val mPart = regexPart.find(fileName)
        if (mPart != null) {
            val base = mPart.groupValues[1].trim('.', '_', '-')
            val partNum = mPart.groupValues[2].toIntOrNull() ?: 1
            return SplitPartInfo(base, partNum, fileName.substringAfterLast('.', ""))
        }

        val m001 = regex001.find(fileName)
        if (m001 != null) {
            val base = m001.groupValues[1].trim('.', '_', '-')
            val partNum = m001.groupValues[2].toIntOrNull() ?: 1
            return SplitPartInfo(base, partNum, fileName.substringAfterLast('.', ""))
        }

        val mZ = regexZ.find(fileName)
        if (mZ != null) {
            val base = mZ.groupValues[1].trim('.', '_', '-')
            val partNum = mZ.groupValues[2].toIntOrNull() ?: 1
            return SplitPartInfo(base, partNum, fileName.substringAfterLast('.', ""))
        }

        return null
    }
}

