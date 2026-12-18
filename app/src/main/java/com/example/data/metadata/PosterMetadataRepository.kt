package com.example.data.metadata

import com.example.data.local.PosterCacheEntity
import com.example.data.local.TeleStreamDao
import com.example.data.model.MediaKind
import com.example.data.model.TelegramMediaItem
import com.example.util.MediaTitleParser
import com.example.util.ParsedMediaQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class ResolvedPoster(
    val posterUrl: String?,
    val matchedTitle: String?,
    val matchedYear: Int?,
    val episodeTag: String?
)

class PosterMetadataRepository(
    private val dao: TeleStreamDao
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val memoryCache = ConcurrentHashMap<String, ResolvedPoster>()
    private val networkSemaphore = Semaphore(4)

    suspend fun resolvePosterForItem(item: TelegramMediaItem): ResolvedPoster? {
        if (item.mediaKind != MediaKind.VIDEO) return null
        val parsed = MediaTitleParser.parse(
            title = item.title,
            fileName = item.fileName,
            caption = item.caption
        ) ?: return null

        val key = parsed.cacheKey
        memoryCache[key]?.let { cached ->
            return cached.copy(episodeTag = parsed.episodeTag)
        }

        val dbCached = withContext(Dispatchers.IO) {
            dao.getPosterCache(key)
        }
        val now = System.currentTimeMillis()
        val negTtlMs = TimeUnit.HOURS.toMillis(12)
        if (dbCached != null && (dbCached.posterUrl != null || (now - dbCached.fetchedAt) < negTtlMs)) {
            val resolved = ResolvedPoster(
                posterUrl = dbCached.posterUrl,
                matchedTitle = dbCached.matchedTitle,
                matchedYear = dbCached.matchedYear,
                episodeTag = parsed.episodeTag
            )
            memoryCache[key] = resolved
            return resolved
        }

        val fetched = networkSemaphore.withPermit {
            // Double-check after waiting on semaphore
            memoryCache[key]?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                lookupRemotePoster(parsed)
            }
        }

        memoryCache[key] = fetched
        withContext(Dispatchers.IO) {
            dao.upsertPosterCache(
                PosterCacheEntity(
                    cacheKey = key,
                    posterUrl = fetched.posterUrl,
                    matchedTitle = fetched.matchedTitle,
                    matchedYear = fetched.matchedYear,
                    fetchedAt = now
                )
            )
        }
        return fetched
    }

    private fun lookupRemotePoster(parsed: ParsedMediaQuery): ResolvedPoster {
        if (parsed.isSeries) {
            fetchFromTvMaze(parsed)?.let { return it }
            fetchFromImdbSuggest(parsed)?.let { return it }
            fetchFromItunes(parsed, entity = "tvSeason")?.let { return it }
        } else {
            fetchFromImdbSuggest(parsed)?.let { return it }
            fetchFromItunes(parsed, entity = "movie")?.let { return it }
            fetchFromTvMaze(parsed)?.let { return it }
        }
        return ResolvedPoster(
            posterUrl = null,
            matchedTitle = parsed.cleanTitle,
            matchedYear = parsed.year,
            episodeTag = parsed.episodeTag
        )
    }

    private fun fetchFromImdbSuggest(parsed: ParsedMediaQuery): ResolvedPoster? {
        val queries = buildList {
            if (parsed.year != null) add("${parsed.cleanTitle} ${parsed.year}")
            add(parsed.cleanTitle)
        }
        for (q in queries) {
            val firstChar = q.firstOrNull { it.isLetterOrDigit() }?.lowercaseChar() ?: 'x'
            val encoded = URLEncoder.encode(q.lowercase(Locale.ROOT), "UTF-8").replace("+", "%20")
            val url = "https://v3.sg.media-imdb.com/suggestion/$firstChar/$encoded.json"
            val body = executeGet(url) ?: continue
            val parsedResp = runCatching { json.decodeFromString<ImdbSuggestResponse>(body) }.getOrNull()
                ?: continue

            val best = parsedResp.d
                .asSequence()
                .filter { entry -> !entry.i?.imageUrl.isNullOrBlank() && entry.qid != "name" }
                .mapNotNull { entry ->
                    val title = entry.l?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val score = scoreCandidate(
                        targetTitle = parsed.cleanTitle,
                        targetYear = parsed.year,
                        targetSeries = parsed.isSeries,
                        candTitle = title,
                        candYear = entry.y,
                        candIsSeries = entry.qid in setOf("tvSeries", "tvMiniSeries")
                    )
                    if (score < 45) null else entry to score
                }
                .maxByOrNull { it.second }
                ?.first

            if (best != null) {
                val rawUrl = best.i?.imageUrl ?: continue
                val sizedUrl = rawUrl.replace("._V1_.jpg", "._V1_UX500_.jpg")
                return ResolvedPoster(
                    posterUrl = sizedUrl,
                    matchedTitle = best.l,
                    matchedYear = best.y ?: parsed.year,
                    episodeTag = parsed.episodeTag
                )
            }
        }
        return null
    }

    private fun fetchFromTvMaze(parsed: ParsedMediaQuery): ResolvedPoster? {
        val encoded = URLEncoder.encode(parsed.cleanTitle, "UTF-8")
        val url = "https://api.tvmaze.com/search/shows?q=$encoded"
        val body = executeGet(url) ?: return null
        val results = runCatching { json.decodeFromString<List<TvMazeSearchItem>>(body) }.getOrNull()
            ?: return null

        val best = results
            .asSequence()
            .mapNotNull { entry ->
                val show = entry.show ?: return@mapNotNull null
                val imageUrl = show.image?.original ?: show.image?.medium ?: return@mapNotNull null
                val showName = show.name ?: return@mapNotNull null
                val premieredYear = show.premiered?.take(4)?.toIntOrNull()
                val score = scoreCandidate(
                    targetTitle = parsed.cleanTitle,
                    targetYear = parsed.year,
                    targetSeries = parsed.isSeries,
                    candTitle = showName,
                    candYear = premieredYear,
                    candIsSeries = true
                )
                if (score < 45) null else Triple(showName, premieredYear, imageUrl) to score
            }
            .maxByOrNull { it.second }
            ?.first ?: return null

        return ResolvedPoster(
            posterUrl = best.third,
            matchedTitle = best.first,
            matchedYear = best.second ?: parsed.year,
            episodeTag = parsed.episodeTag
        )
    }

    private fun fetchFromItunes(parsed: ParsedMediaQuery, entity: String): ResolvedPoster? {
        val term = if (parsed.year != null) "${parsed.cleanTitle} ${parsed.year}" else parsed.cleanTitle
        val encoded = URLEncoder.encode(term, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&entity=$entity&limit=6"
        val body = executeGet(url) ?: return null
        val resp = runCatching { json.decodeFromString<ItunesSearchResponse>(body) }.getOrNull()
            ?: return null

        val best = resp.results
            .asSequence()
            .mapNotNull { item ->
                val title = item.trackName ?: item.collectionName ?: return@mapNotNull null
                val art = item.artworkUrl100 ?: return@mapNotNull null
                val relYear = item.releaseDate?.take(4)?.toIntOrNull()
                val score = scoreCandidate(
                    targetTitle = parsed.cleanTitle,
                    targetYear = parsed.year,
                    targetSeries = parsed.isSeries,
                    candTitle = title,
                    candYear = relYear,
                    candIsSeries = entity == "tvSeason"
                )
                if (score < 45) null else Triple(title, relYear, art) to score
            }
            .maxByOrNull { it.second }
            ?.first ?: return null

        val highResArt = best.third
            .replace("100x100bb", "600x900bb")
            .replace("100x100", "600x900")

        return ResolvedPoster(
            posterUrl = highResArt,
            matchedTitle = best.first,
            matchedYear = best.second ?: parsed.year,
            episodeTag = parsed.episodeTag
        )
    }

    private fun executeGet(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "TeleStream/1.0 (Android TV)")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun scoreCandidate(
        targetTitle: String,
        targetYear: Int?,
        targetSeries: Boolean,
        candTitle: String,
        candYear: Int?,
        candIsSeries: Boolean
    ): Int {
        val normTarget = normalizeForMatch(targetTitle)
        val normCand = normalizeForMatch(candTitle)
        if (normTarget.isBlank() || normCand.isBlank()) return 0

        var score = 0
        when {
            normTarget == normCand -> score += 70
            normCand.startsWith(normTarget) || normTarget.startsWith(normCand) -> score += 52
            normCand.contains(normTarget) || normTarget.contains(normCand) -> score += 40
            else -> {
                val targetTokens = normTarget.split(' ').filter { it.length > 1 }.toSet()
                val candTokens = normCand.split(' ').filter { it.length > 1 }.toSet()
                if (targetTokens.isEmpty() || candTokens.isEmpty()) return 0
                val overlap = targetTokens.intersect(candTokens).size.toFloat() / maxOf(targetTokens.size, candTokens.size)
                score += (overlap * 60f).toInt()
            }
        }

        if (targetYear != null && candYear != null) {
            val diff = abs(targetYear - candYear)
            when {
                diff == 0 -> score += 35
                diff == 1 -> score += 15
                diff >= 4 -> score -= 25
            }
        }

        if (targetSeries == candIsSeries) {
            score += 12
        } else {
            score -= 8
        }

        return score
    }

    private fun normalizeForMatch(text: String): String {
        return text.lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

@Serializable
private data class ImdbSuggestResponse(
    val d: List<ImdbSuggestEntry> = emptyList()
)

@Serializable
private data class ImdbSuggestEntry(
    val l: String? = null,
    val y: Int? = null,
    val qid: String? = null,
    val i: ImdbImage? = null
)

@Serializable
private data class ImdbImage(
    val imageUrl: String? = null
)

@Serializable
private data class TvMazeSearchItem(
    val show: TvMazeShow? = null
)

@Serializable
private data class TvMazeShow(
    val name: String? = null,
    val premiered: String? = null,
    val image: TvMazeImage? = null
)

@Serializable
private data class TvMazeImage(
    val medium: String? = null,
    val original: String? = null
)

@Serializable
private data class ItunesSearchResponse(
    @SerialName("results") val results: List<ItunesResultItem> = emptyList()
)

@Serializable
private data class ItunesResultItem(
    val trackName: String? = null,
    val collectionName: String? = null,
    val releaseDate: String? = null,
    val artworkUrl100: String? = null
)
