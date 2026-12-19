package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.TelegramMediaItem
import com.example.ui.theme.LocalTeleStreamColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.CatalogEntry
import com.example.util.FormatUtils
import com.example.util.SeriesEpisodeGroup
import com.example.util.SeriesGrouper
import java.io.File

/**
 * Full-screen/cinema modal displaying all episodes belonging to a grouped series
 * sorted cleanly as S01E01, S01E02, etc. with season tabs and per-episode quality pickers.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeriesEpisodesDialog(
    series: CatalogEntry.Series,
    onPlayEpisode: (TelegramMediaItem, List<TelegramMediaItem>, Boolean) -> Unit,
    onToggleDownload: (TelegramMediaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalTeleStreamColors.current
    val seasons = remember(series.episodeGroups) { series.seasons }
    var selectedSeason by remember(series.seriesKey, seasons) {
        mutableStateOf(seasons.firstOrNull())
    }
    var selectedVersionByEp by remember(series.seriesKey) {
        mutableStateOf<Map<String, String>>(emptyMap())
    }
    val visibleGroups = remember(series.episodeGroups, selectedSeason, seasons) {
        if (seasons.size <= 1 || selectedSeason == null) {
            series.episodeGroups
        } else {
            series.episodeGroups.filter { it.season == selectedSeason }
        }
    }
    val resumeEp = series.resumeEpisode ?: series.episodes.first()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 820.dp)
                .heightIn(max = 560.dp)
                .testTag("series_episodes_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0A0D13),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header banner with subtle poster backdrop fade
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(128.dp)
                        .background(Color(0xFF101520))
                ) {
                    val bannerModel: Any? = when {
                        !series.representative.posterUrl.isNullOrBlank() -> series.representative.posterUrl
                        !series.representative.thumbnailPath.isNullOrBlank() -> File(series.representative.thumbnailPath)
                        else -> null
                    }
                    if (bannerModel != null) {
                        val req = ImageRequest.Builder(LocalContext.current)
                            .data(bannerModel)
                            .size(720, 260)
                            .crossfade(false)
                            .build()
                        AsyncImage(
                            model = req,
                            contentDescription = series.seriesTitle,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            alpha = 0.42f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color(0xFF0A0D13).copy(alpha = 0.96f),
                                    0.65f to Color(0xFF0A0D13).copy(alpha = 0.72f),
                                    1.0f to Color(0xFF0A0D13).copy(alpha = 0.50f)
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "T",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = extColors.cinemaAccent
                                )
                                Text(
                                    text = "SERIES · ${series.episodeCount} EPISODES",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        letterSpacing = 2.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                            Text(
                                text = series.seriesTitle.uppercase(),
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                series.year?.let { y ->
                                    Text(
                                        text = y.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White.copy(alpha = 0.82f)
                                    )
                                }
                                Text(
                                    text = FormatUtils.formatBytes(series.totalSizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.68f)
                                )
                                if (series.representative.chatTitle.isNotBlank()) {
                                    Text(
                                        text = series.representative.chatTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = extColors.streamGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TvFocusPillButton(
                                text = if (resumeEp.resumePositionMs > 0L) {
                                    "Resume ${SeriesGrouper.formatEpisodeBadge(resumeEp, series.episodes.indexOf(resumeEp))}"
                                } else {
                                    "Play ${SeriesGrouper.formatEpisodeBadge(series.episodes.first(), 0)}"
                                },
                                icon = Icons.Filled.PlayArrow,
                                isPrimary = true,
                                onClick = {
                                    onPlayEpisode(resumeEp, series.episodes, false)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("series_play_primary_button")
                            )
                            TvFocusIconButton(
                                onClick = onDismiss,
                                icon = Icons.Filled.Close,
                                contentDescription = "Close episodes"
                            )
                        }
                    }
                }

                // Optional season filter chips if series spans multiple seasons
                if (seasons.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(seasons) { seasonNum ->
                            val label = if (seasonNum == Int.MAX_VALUE) "Specials" else "Season $seasonNum"
                            TvFocusPillButton(
                                text = label,
                                isSelected = selectedSeason == seasonNum,
                                onClick = { selectedSeason = seasonNum }
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                }

                // Sorted episodes list (S01E01, S01E02, ...)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = visibleGroups,
                        key = { _, g -> g.key }
                    ) { _, group ->
                        val chosenKey = selectedVersionByEp[group.key]
                        val episode = group.versions.firstOrNull { it.stableKey == chosenKey }
                            ?: group.resumeVersion
                            ?: group.primary
                        SeriesEpisodeRow(
                            group = group,
                            episode = episode,
                            onSelectVersion = { v ->
                                selectedVersionByEp = selectedVersionByEp + (group.key to v.stableKey)
                            },
                            onPlay = { v ->
                                val epQueue = series.episodeGroups.map { g ->
                                    if (g.key == group.key) v else g.resumeVersion ?: g.primary
                                }
                                onPlayEpisode(v, epQueue, false)
                                onDismiss()
                            },
                            onToggleDownload = { onToggleDownload(episode) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesEpisodeRow(
    group: SeriesEpisodeGroup,
    episode: TelegramMediaItem,
    onSelectVersion: (TelegramMediaItem) -> Unit,
    onPlay: (TelegramMediaItem) -> Unit,
    onToggleDownload: () -> Unit
) {
    val badge = group.badge
    val extColors = LocalTeleStreamColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bgColor by animateColorAsState(
        targetValue = if (isFocused) Color(0xFF1F2736) else Color(0xFF131822),
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "episodeRowBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "episodeRowBorder"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { onPlay(episode) }
            )
            .testTag("series_episode_row_${badge}")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1E2430)),
                    contentAlignment = Alignment.Center
                ) {
                    val thumbModel: Any? = when {
                        !episode.thumbnailPath.isNullOrBlank() -> File(episode.thumbnailPath)
                        !episode.posterUrl.isNullOrBlank() -> episode.posterUrl
                        else -> null
                    }
                    if (thumbModel != null) {
                        val req = ImageRequest.Builder(LocalContext.current)
                            .data(thumbModel)
                            .size(220, 124)
                            .crossfade(false)
                            .build()
                        AsyncImage(
                            model = req,
                            contentDescription = badge,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (episode.resumePositionMs > 0L && episode.durationMs > 0L) {
                        val progress = (episode.resumePositionMs.toFloat() / episode.durationMs.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.BottomCenter),
                            color = extColors.cinemaAccent,
                            trackColor = Color.White.copy(alpha = 0.30f)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = extColors.cinemaAccent,
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = SeriesGrouper.qualityLabel(episode),
                            style = MaterialTheme.typography.labelSmall,
                            color = extColors.streamGreen
                        )
                        if (group.hasMultipleVersions) {
                            Text(
                                text = "${group.versions.size} qualities",
                                style = MaterialTheme.typography.labelSmall,
                                color = extColors.badgeAmber
                            )
                        }
                    }

                    Text(
                        text = episode.fileName.ifBlank { episode.title },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val meta = buildList {
                        if (episode.durationSeconds > 0) add(FormatUtils.formatDuration(episode.durationMs))
                        if (episode.fileSizeBytes > 0L) add(FormatUtils.formatBytes(episode.fileSizeBytes))
                        if (episode.resumePositionMs > 0L) {
                            add("Resume ${FormatUtils.formatDuration(episode.resumePositionMs)}")
                        }
                    }.joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1
                        )
                    }
                }

                TvFocusIconButton(
                    onClick = onToggleDownload,
                    icon = if (episode.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                    contentDescription = "Download episode",
                    isActive = episode.isDownloading,
                    tint = when {
                        episode.isDownloaded -> extColors.streamGreen
                        episode.isDownloading -> MaterialTheme.colorScheme.primary
                        else -> Color.White.copy(alpha = 0.72f)
                    }
                )

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isFocused) Color.White else Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_media),
                            tint = if (isFocused) Color(0xFF090C12) else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (group.hasMultipleVersions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 108.dp)
                ) {
                    group.versions.forEach { version ->
                        val isChosen = version.stableKey == episode.stableKey
                        TvFocusPillButton(
                            text = "${SeriesGrouper.qualityLabel(version)} • ${FormatUtils.formatBytes(version.fileSizeBytes)}",
                            isSelected = isChosen,
                            onClick = {
                                if (isChosen) onPlay(version) else onSelectVersion(version)
                            }
                        )
                    }
                }
            }
        }
    }
}
