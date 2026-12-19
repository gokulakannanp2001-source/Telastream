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

    private val videoExtensions = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "ts", "flv", "wmv", "mpg", "mpeg", "3gp", "m2ts", "mts"
    )
    private val audioExtensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav")
    private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "bin")

    private val videoExtensionsRegex = Regex(
        "\\.(mp4|mkv|webm|mov|avi|m4v|ts|flv|mpg|mpeg|wmv|3gp|m2ts|mts|mp3|flac|m4a|aac|ogg|opus|wav)$",
        RegexOption.IGNORE_CASE
    )
    private val trailingSplitArchiveRegex = Regex(
        "(?:[._\\-\\s]+(?:zip|rar|7z|tar|gz|bin|mp4|mkv|webm|mov|avi|m4v|ts|flv|wmv|mpg|mpeg))?[._\\-\\s]+(?:part[._-]?\\d+|\\d{3,4}|[zr]\\d{2})$|" +
            "[._-]part[._-]?\\d+[._-](?:zip|rar|7z|tar|bin|mp4|mkv|webm|mov|avi|m4v|ts|flv|wmv|mpg|mpeg)$|" +
            "\\.(?:zip|rar|7z|z\\d{2}|r\\d{2})$",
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

    // Split archive / split video patterns:
    // 1. Movie.2024.1080p.zip.001, Movie.mkv.002, Movie.2024.001, Movie.zip.0001
    private val splitNumericRegex = Regex(
        "^(.*?)[._\\-\\s]+(\\d{3,4})$",
        RegexOption.IGNORE_CASE
    )
    // 2. Movie.part1.rar, Movie.part01.zip, Movie.part1.7z, Movie.part01.mkv
    private val splitPartExtRegex = Regex(
        "^(.*?)[._\\-\\s]part[._-]?(\\d{1,4})\\.(rar|zip|7z|tar|gz|bin|mp4|mkv|webm|mov|avi|m4v|ts|flv|wmv|mpg|mpeg)$",
        RegexOption.IGNORE_CASE
    )
    // 3. Movie.z01, Movie.z02 (WinZip split) and Movie.r00, Movie.r01 (WinRAR split)
    private val splitZrRegex = Regex(
        "^(.*?)\\.([zr])(\\d{2})$",
        RegexOption.IGNORE_CASE
    )
    // 4. Companion main volume for WinZip (.zip) or WinRAR (.rar)
    private val companionMainVolumeRegex = Regex(
        "^(.*?)\\.(zip|rar)$",
        RegexOption.IGNORE_CASE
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

        // Strip split archive / volume suffixes first (e.g. ".zip.001", ".mkv.002", ".part1.rar", ".z01")
        text = stripSplitAndMediaExtensions(text)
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

    private fun stripSplitAndMediaExtensions(raw: String): String {
        val split = parseSplitPart(raw)
        if (split != null && split.isMultiPartFormat) {
            return split.baseTitle
                .replace(videoExtensionsRegex, "")
                .replace(Regex("\\.(zip|rar|7z|tar|gz|bin)$", RegexOption.IGNORE_CASE), "")
        }
        return raw
            .replace(videoExtensionsRegex, "")
            .replace(trailingSplitArchiveRegex, "")
            .replace(videoExtensionsRegex, "")
    }

    data class SplitPartInfo(
        val baseTitle: String,
        val groupKey: String,
        val partNumber: Int,
        val extension: String,
        val innerExtension: String = "",
        val isMultiPartFormat: Boolean = true,
        val isCompanionMainVolume: Boolean = false
    )

    fun parseSplitPart(fileName: String): SplitPartInfo? {
        val trimmed = fileName.trim()
        if (trimmed.isBlank()) return null

        // 1. Movie.part1.rar / Movie.part01.zip / Movie.part1.mkv
        splitPartExtRegex.find(trimmed)?.let { match ->
            val rawBase = match.groupValues[1].trim('.', '_', '-', ' ')
            val partNum = match.groupValues[2].toIntOrNull() ?: return@let
            val ext = match.groupValues[3].lowercase(Locale.ROOT)
            if (rawBase.length >= 2) {
                return SplitPartInfo(
                    baseTitle = rawBase,
                    groupKey = "${normalizeGroupKey(rawBase)}|part|$ext",
                    partNumber = partNum,
                    extension = ext,
                    innerExtension = ext,
                    isMultiPartFormat = true,
                    isCompanionMainVolume = false
                )
            }
        }

        // 2. Movie.z01 / Movie.r00
        splitZrRegex.find(trimmed)?.let { match ->
            val rawBase = match.groupValues[1].trim('.', '_', '-', ' ')
            val family = match.groupValues[2].lowercase(Locale.ROOT) // "z" or "r"
            val partNum = match.groupValues[3].toIntOrNull() ?: return@let
            if (rawBase.length >= 2) {
                val innerExt = if (family == "z") "zip" else "rar"
                // For WinRAR (.r00, .r01...), .rar is part 0 and .r00 is part 1
                val normalizedPart = if (family == "r") partNum + 1 else partNum
                return SplitPartInfo(
                    baseTitle = rawBase,
                    groupKey = "${normalizeGroupKey(rawBase)}|$innerExt",
                    partNumber = normalizedPart,
                    extension = "$family${match.groupValues[3]}",
                    innerExtension = innerExt,
                    isMultiPartFormat = true,
                    isCompanionMainVolume = false
                )
            }
        }

        // 3. Movie.zip.001 / Movie.mkv.002 / Movie.7z.001 / Movie.2024.001 / Movie.zip.0001
        splitNumericRegex.find(trimmed)?.let { match ->
            val rawBase = match.groupValues[1].trim('.', '_', '-', ' ')
            val digits = match.groupValues[2]
            val partNum = digits.toIntOrNull() ?: return@let
            val innerExt = rawBase.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val hasKnownInnerExt = innerExt in archiveExtensions || innerExt in videoExtensions || innerExt in audioExtensions

            // Guard against 4-digit release years like "Movie.2024"
            val isLikelyYear = digits.length == 4 && (digits.startsWith("19") || digits.startsWith("20")) && !hasKnownInnerExt
            if (!isLikelyYear && rawBase.length >= 2 && partNum >= 0) {
                val cleanBase = if (hasKnownInnerExt) {
                    rawBase.substringBeforeLast('.').trim('.', '_', '-', ' ')
                } else {
                    rawBase
                }
                val finalBase = if (cleanBase.length >= 2) cleanBase else rawBase
                val keySuffix = if (hasKnownInnerExt) "num|$innerExt" else "num"
                return SplitPartInfo(
                    baseTitle = finalBase,
                    groupKey = "${normalizeGroupKey(finalBase)}|$keySuffix",
                    partNumber = partNum,
                    extension = digits,
                    innerExtension = if (hasKnownInnerExt) innerExt else "",
                    isMultiPartFormat = true,
                    isCompanionMainVolume = false
                )
            }
        }

        // 4. Companion main volume (.zip for .z01/.z02, or .rar for .r00/.r01)
        companionMainVolumeRegex.find(trimmed)?.let { match ->
            val rawBase = match.groupValues[1].trim('.', '_', '-', ' ')
            val ext = match.groupValues[2].lowercase(Locale.ROOT)
            if (rawBase.length >= 2) {
                // WinZip puts central dir in .zip (last volume); WinRAR starts with .rar (first volume)
                val partOrder = if (ext == "rar") 0 else Int.MAX_VALUE
                return SplitPartInfo(
                    baseTitle = rawBase,
                    groupKey = "${normalizeGroupKey(rawBase)}|$ext",
                    partNumber = partOrder,
                    extension = ext,
                    innerExtension = ext,
                    isMultiPartFormat = false,
                    isCompanionMainVolume = true
                )
            }
        }

        return null
    }

    fun inferSplitMimeType(fileName: String, serverMimeType: String): String {
        val split = parseSplitPart(fileName)
        val ext = split?.innerExtension?.ifBlank { fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) }
            ?: fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts", "m2ts", "mts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            "zip" -> "application/zip"
            "rar" -> "application/x-rar-compressed"
            "7z" -> "application/x-7z-compressed"
            else -> serverMimeType.ifBlank { "video/x-matroska" }
        }
    }

    fun isKnownAudioExtension(ext: String): Boolean = ext.lowercase(Locale.ROOT) in audioExtensions

    private fun normalizeGroupKey(value: String): String {
        return value.lowercase(Locale.ROOT)
            .replace(Regex("[._\\-\\s]+"), " ")
            .trim()
    }
}
