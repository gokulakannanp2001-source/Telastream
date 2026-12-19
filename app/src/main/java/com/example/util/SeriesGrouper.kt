package com.example.util

import androidx.compose.runtime.Immutable
import com.example.data.model.MediaKind
import com.example.data.model.TelegramMediaItem
import java.util.Locale

@Immutable
data class SeriesEpisodeGroup(
    val badge: String,
    val season: Int,
    val episode: Int,
    val versions: List<TelegramMediaItem>
) {
    val key: String get() = "${season}_${episode}_$badge"
    val primary: TelegramMediaItem
        get() = versions.firstOrNull { !it.posterUrl.isNullOrBlank() || !it.thumbnailPath.isNullOrBlank() }
            ?: versions.first()
    val resumeVersion: TelegramMediaItem?
        get() = versions.filter { it.resumePositionMs > 0L }.maxByOrNull { it.dateEpochSeconds }
    val hasMultipleVersions: Boolean get() = versions.size > 1
}

@Immutable
sealed interface CatalogEntry {
    val key: String
    val representative: TelegramMediaItem
    val displayTitle: String
    val year: Int?

    @Immutable
    data class Movie(
        val versions: List<TelegramMediaItem>,
        val movieKey: String = versions.first().stableKey
    ) : CatalogEntry {
        constructor(item: TelegramMediaItem) : this(versions = listOf(item), movieKey = item.stableKey)

        val item: TelegramMediaItem
            get() = versions.firstOrNull { it.resumePositionMs > 0L } ?: versions.first()
        override val key: String get() = if (versions.size > 1) "movie_$movieKey" else versions.first().stableKey
        override val representative: TelegramMediaItem
            get() = versions.firstOrNull { !it.posterUrl.isNullOrBlank() || !it.thumbnailPath.isNullOrBlank() }
                ?: versions.first()
        override val displayTitle: String
            get() = representative.matchedTitle?.takeIf { it.isNotBlank() }
                ?: MediaTitleParser.parse(representative.title, representative.fileName, representative.caption)?.cleanTitle
                ?: representative.title
        override val year: Int? get() = versions.firstNotNullOfOrNull { it.matchedYear }
        val hasMultipleVersions: Boolean get() = versions.size > 1
        val versionCount: Int get() = versions.size
    }

    @Immutable
    data class Series(
        val seriesKey: String,
        val seriesTitle: String,
        override val year: Int?,
        val episodeGroups: List<SeriesEpisodeGroup>
    ) : CatalogEntry {
        override val key: String get() = "series_$seriesKey"
        /** One best/preferred TelegramMediaItem per episode for clean queue playback (S01E01 -> S01E02 -> ...). */
        val episodes: List<TelegramMediaItem>
            get() = episodeGroups.map { it.resumeVersion ?: it.primary }
        val allItems: List<TelegramMediaItem>
            get() = episodeGroups.flatMap { it.versions }
        override val representative: TelegramMediaItem
            get() = episodes.firstOrNull { !it.posterUrl.isNullOrBlank() || !it.thumbnailPath.isNullOrBlank() }
                ?: episodes.first()
        override val displayTitle: String get() = seriesTitle
        val episodeCount: Int get() = episodeGroups.size
        val resumeEpisode: TelegramMediaItem?
            get() = episodeGroups
                .mapNotNull { it.resumeVersion }
                .maxByOrNull { it.dateEpochSeconds }
        val seasons: List<Int>
            get() = episodeGroups
                .map { it.season }
                .distinct()
                .sorted()
        val totalSizeBytes: Long get() = episodeGroups.sumOf { it.primary.fileSizeBytes }
    }
}

/**
 * Groups TV series episodes (S01E01, S01E02, 1x03, EP01, etc.) under a single series poster,
 * groups multiple quality/file versions of the same episode together, and groups multiple
 * quality/file versions of the same movie under one movie poster.
 */
object SeriesGrouper {

    private val seasonEpisodeRegex = Regex("(?i)^S(\\d{1,2})E(\\d{1,3})$")
    private val seasonOnlyRegex = Regex("(?i)^S(\\d{1,2})$")
    private val episodeOnlyRegex = Regex("(?i)^(?:EP|E)(\\d{1,3})$")
    private val resolutionTagRegex = Regex("(?i)\\b(2160p|4k|uhd|1440p|1080p|720p|576p|480p|360p)\\b")

    fun group(items: List<TelegramMediaItem>): List<CatalogEntry> {
        if (items.isEmpty()) return emptyList()

        data class ParsedItem(
            val isSeries: Boolean,
            val groupKey: String,
            val displayName: String,
            val year: Int?,
            val episodeTag: String?,
            val item: TelegramMediaItem
        )

        val seriesBuckets = linkedMapOf<String, MutableList<ParsedItem>>()
        val movieBuckets = linkedMapOf<String, MutableList<ParsedItem>>()
        val orderedTokens = mutableListOf<Pair<Boolean, Any>>() // (isSeries, keyOrRawItem)
        val emittedSeriesKeys = mutableSetOf<String>()
        val emittedMovieKeys = mutableSetOf<String>()

        for (item in items) {
            if (item.mediaKind != MediaKind.VIDEO) {
                orderedTokens.add(false to item)
                continue
            }

            val parsed = MediaTitleParser.parse(item.title, item.fileName, item.caption)
            val resolvedTag = item.episodeTag?.takeIf { it.isNotBlank() } ?: parsed?.episodeTag
            val isSeriesItem = !resolvedTag.isNullOrBlank() || (parsed?.isSeries == true)

            val rawName = when {
                !item.matchedTitle.isNullOrBlank() -> item.matchedTitle
                parsed != null && parsed.cleanTitle.isNotBlank() -> parsed.cleanTitle
                else -> item.title
            }
            val year = item.matchedYear ?: parsed?.year
            val normalizedTitleKey = normalizeKey(rawName)

            if (normalizedTitleKey.length < 2) {
                orderedTokens.add(false to item)
                continue
            }

            val normalizedItem = item.copy(
                episodeTag = item.episodeTag?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
                    ?: resolvedTag?.uppercase(Locale.US),
                matchedTitle = item.matchedTitle?.takeIf { it.isNotBlank() } ?: rawName,
                matchedYear = item.matchedYear ?: year
            )

            if (isSeriesItem) {
                val entry = ParsedItem(
                    isSeries = true,
                    groupKey = normalizedTitleKey,
                    displayName = rawName,
                    year = year,
                    episodeTag = normalizedItem.episodeTag,
                    item = normalizedItem
                )
                seriesBuckets.getOrPut(normalizedTitleKey) { mutableListOf() }.add(entry)
                if (emittedSeriesKeys.add(normalizedTitleKey)) {
                    orderedTokens.add(true to normalizedTitleKey)
                }
            } else {
                val movieGroupKey = "$normalizedTitleKey|${year ?: 0}"
                val entry = ParsedItem(
                    isSeries = false,
                    groupKey = movieGroupKey,
                    displayName = rawName,
                    year = year,
                    episodeTag = null,
                    item = normalizedItem
                )
                movieBuckets.getOrPut(movieGroupKey) { mutableListOf() }.add(entry)
                if (emittedMovieKeys.add(movieGroupKey)) {
                    orderedTokens.add(false to movieGroupKey)
                }
            }
        }

        val result = mutableListOf<CatalogEntry>()
        for ((isSeries, token) in orderedTokens) {
            when {
                token is TelegramMediaItem -> result.add(CatalogEntry.Movie(token))
                !isSeries && token is String -> {
                    val bucket = movieBuckets[token] ?: continue
                    val sortedVersions = sortVersionsByQuality(bucket.map { it.item })
                    result.add(
                        CatalogEntry.Movie(
                            versions = sortedVersions,
                            movieKey = token
                        )
                    )
                }
                isSeries && token is String -> {
                    val bucket = seriesBuckets[token] ?: continue
                    val groupedByEp = linkedMapOf<String, MutableList<ParsedItem>>()
                    for (cand in bucket) {
                        val (s, e) = parseSeasonEpisode(cand.episodeTag)
                        val epKey = if (s == Int.MAX_VALUE && e == Int.MAX_VALUE) {
                            "raw_${cand.item.stableKey}"
                        } else {
                            "S%02dE%02d".format(Locale.US, s, e)
                        }
                        groupedByEp.getOrPut(epKey) { mutableListOf() }.add(cand)
                    }

                    val episodeGroups = groupedByEp.entries.map { (_, epItems) ->
                        val firstTag = epItems.firstNotNullOfOrNull { it.episodeTag }
                        val (season, episode) = parseSeasonEpisode(firstTag)
                        val badge = firstTag?.uppercase(Locale.US)
                            ?: if (season != Int.MAX_VALUE && episode != Int.MAX_VALUE) {
                                "S%02dE%02d".format(Locale.US, season, episode)
                            } else "EP01"
                        SeriesEpisodeGroup(
                            badge = badge,
                            season = season,
                            episode = episode,
                            versions = sortVersionsByQuality(epItems.map { it.item })
                        )
                    }.sortedWith(
                        compareBy<SeriesEpisodeGroup>(
                            { it.season },
                            { it.episode },
                            { it.badge }
                        )
                    )

                    if (episodeGroups.size == 1 && !episodeGroups.first().hasMultipleVersions) {
                        // Single episode with single quality remains directly inspectable as a Movie entry
                        result.add(CatalogEntry.Movie(episodeGroups.first().versions))
                    } else {
                        val bestTitle = bucket
                            .map { it.displayName.trim() }
                            .filter { it.isNotBlank() }
                            .maxByOrNull { name ->
                                val hasMixedCase = name.any { it.isUpperCase() } && name.any { it.isLowerCase() }
                                (if (hasMixedCase) 10 else 0) + name.length.coerceAtMost(40)
                            } ?: bucket.first().displayName

                        val bestYear = bucket.firstNotNullOfOrNull { it.year }

                        result.add(
                            CatalogEntry.Series(
                                seriesKey = token,
                                seriesTitle = bestTitle,
                                year = bestYear,
                                episodeGroups = episodeGroups
                            )
                        )
                    }
                }
            }
        }

        return result
    }

    /**
     * Sorts multiple quality/file versions of the same movie or episode highest-quality first,
     * then largest file size first, keeping downloaded copies prioritized on ties.
     */
    fun sortVersionsByQuality(versions: List<TelegramMediaItem>): List<TelegramMediaItem> {
        return versions.distinctBy { it.stableKey }.sortedWith(
            compareByDescending<TelegramMediaItem> { resolutionRank(it) }
                .thenByDescending { if (it.isDownloaded) 1 else 0 }
                .thenByDescending { it.fileSizeBytes }
                .thenByDescending { it.dateEpochSeconds }
        )
    }

    fun qualityLabel(item: TelegramMediaItem): String {
        val fromHeight = item.resolutionLabel
        if (!fromHeight.isNullOrBlank()) return fromHeight

        val match = resolutionTagRegex.find(item.fileName)?.value
            ?: resolutionTagRegex.find(item.title)?.value
        if (!match.isNullOrBlank()) {
            return when (match.lowercase(Locale.ROOT)) {
                "2160p", "4k", "uhd" -> "4K"
                else -> match.lowercase(Locale.ROOT)
            }
        }

        val split = MediaTitleParser.parseSplitPart(item.fileName)
        val ext = split?.innerExtension?.takeIf { it.isNotBlank() }
            ?: item.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "mkv", "mp4", "webm", "avi", "mov", "ts", "m4v" -> ext.uppercase(Locale.US)
            "zip", "rar", "7z" -> "${ext.uppercase(Locale.US)} ARCHIVE"
            else -> "HD"
        }
    }

    private fun resolutionRank(item: TelegramMediaItem): Int {
        if (item.height > 0) return item.height
        val lower = "${item.fileName} ${item.title}".lowercase(Locale.ROOT)
        return when {
            lower.contains("2160p") || lower.contains("4k") || lower.contains("uhd") -> 2160
            lower.contains("1440p") -> 1440
            lower.contains("1080p") -> 1080
            lower.contains("720p") -> 720
            lower.contains("576p") -> 576
            lower.contains("480p") -> 480
            lower.contains("360p") -> 360
            else -> 0
        }
    }

    fun parseSeasonEpisode(episodeTag: String?): Pair<Int, Int> {
        val tag = episodeTag?.trim().orEmpty()
        if (tag.isBlank()) return Int.MAX_VALUE to Int.MAX_VALUE

        seasonEpisodeRegex.matchEntire(tag)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: 1
            val e = m.groupValues[2].toIntOrNull() ?: 0
            return s to e
        }
        seasonOnlyRegex.matchEntire(tag)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: 1
            return s to 0
        }
        episodeOnlyRegex.matchEntire(tag)?.let { m ->
            val e = m.groupValues[1].toIntOrNull() ?: 0
            return 1 to e
        }
        return Int.MAX_VALUE to Int.MAX_VALUE
    }

    fun formatEpisodeBadge(episode: TelegramMediaItem, index: Int): String {
        val tag = episode.episodeTag?.trim()?.uppercase(Locale.US)
        if (!tag.isNullOrBlank()) return tag
        return "EP%02d".format(Locale.US, index + 1)
    }

    private fun normalizeKey(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
