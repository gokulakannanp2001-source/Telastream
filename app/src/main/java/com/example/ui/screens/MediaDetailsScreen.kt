package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.TelegramMediaItem
import com.example.ui.components.TvFocusIconButton
import com.example.ui.components.TvFocusPillButton
import com.example.ui.components.TvFocusPivotLayout
import com.example.ui.components.TvMotion
import com.example.ui.theme.LocalTeleStreamColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.CatalogEntry
import com.example.util.FormatUtils
import com.example.util.SeriesEpisodeGroup
import com.example.util.SeriesGrouper
import java.io.File
import kotlinx.coroutines.delay

/**
 * Full-screen obsidian cinema Details page shown when clicking a movie or series on Home/Channels
 * before launching playback. Displays metadata, quality/file version selector for multi-version movies,
 * and season-filtered episode rows (with per-episode quality pickers) for series.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun MediaDetailsScreen(
    entry: CatalogEntry,
    defaultQueue: List<TelegramMediaItem>,
    onBack: () -> Unit,
    onPlay: (TelegramMediaItem, List<TelegramMediaItem>, Boolean) -> Unit,
    onToggleDownload: (TelegramMediaItem) -> Unit,
    onDeleteCache: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val extColors = LocalTeleStreamColors.current
    val context = LocalContext.current

    // Track selected quality/file version for Movie entries
    var selectedMovieKey by remember(entry.key) {
        mutableStateOf(
            when (entry) {
                is CatalogEntry.Movie -> entry.item.stableKey
                is CatalogEntry.Series -> (entry.resumeEpisode ?: entry.episodes.first()).stableKey
            }
        )
    }
    val activeItem = remember(entry, selectedMovieKey) {
        when (entry) {
            is CatalogEntry.Movie -> entry.versions.firstOrNull { it.stableKey == selectedMovieKey } ?: entry.item
            is CatalogEntry.Series -> entry.allItems.firstOrNull { it.stableKey == selectedMovieKey }
                ?: entry.resumeEpisode ?: entry.episodes.first()
        }
    }

    val seasons = remember(entry) {
        if (entry is CatalogEntry.Series) entry.seasons else emptyList()
    }
    var selectedSeason by remember(entry.key, seasons) {
        mutableStateOf(seasons.firstOrNull())
    }
    val visibleEpisodeGroups = remember(entry, selectedSeason, seasons) {
        if (entry is CatalogEntry.Series) {
            if (seasons.size <= 1 || selectedSeason == null) entry.episodeGroups
            else entry.episodeGroups.filter { it.season == selectedSeason }
        } else emptyList()
    }

    // Track selected quality version per episode group
    var selectedEpVersionKeys by remember(entry.key) {
        mutableStateOf<Map<String, String>>(emptyMap())
    }
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(entry.key) {
        delay(48L)
        runCatching { playFocusRequester.requestFocus() }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("media_details_screen")
    ) {
        val isWide = maxWidth >= 640.dp
        val heroHeight = if (isWide) (maxHeight * 0.62f).coerceIn(240.dp, 390.dp) else 290.dp

        TvFocusPivotLayout(parentFraction = 0.16f) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentPadding = PaddingValues(bottom = 36.dp)
            ) {
            // Top Hero Backdrop & Metadata Stack
            item(key = "details_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                        .background(Color.Black)
                ) {
                    val backdropModel: Any? = when {
                        !activeItem.posterUrl.isNullOrBlank() -> activeItem.posterUrl
                        !activeItem.thumbnailPath.isNullOrBlank() -> File(activeItem.thumbnailPath)
                        !entry.representative.posterUrl.isNullOrBlank() -> entry.representative.posterUrl
                        !entry.representative.thumbnailPath.isNullOrBlank() -> File(entry.representative.thumbnailPath)
                        else -> null
                    }
                    if (backdropModel != null) {
                        val req = remember(backdropModel) {
                            ImageRequest.Builder(context)
                                .data(backdropModel)
                                .size(960, 540)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = req,
                            contentDescription = entry.displayTitle,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier
                                .fillMaxWidth(if (isWide) 0.78f else 1f)
                                .fillMaxHeight()
                                .align(Alignment.TopEnd)
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_cinema_hero),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.65f,
                            modifier = Modifier
                                .fillMaxWidth(if (isWide) 0.78f else 1f)
                                .fillMaxHeight()
                                .align(Alignment.TopEnd)
                        )
                    }

                    // Left-to-right obsidian vignette
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color.Black,
                                    0.28f to Color.Black.copy(alpha = 0.94f),
                                    0.58f to Color.Black.copy(alpha = 0.56f),
                                    0.88f to Color.Transparent
                                )
                            )
                    )
                    // Vertical fade into pure black content section below
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.55f),
                                    0.22f to Color.Transparent,
                                    0.64f to Color.Black.copy(alpha = 0.55f),
                                    1.0f to Color.Black
                                )
                            )
                    )

                    // Top-left back button
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(horizontal = if (isWide) 18.dp else 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TvFocusIconButton(
                            onClick = onBack,
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            modifier = Modifier.testTag("details_back_button")
                        )
                    }

                    // Hero metadata stack anchored bottom-left
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = if (isWide) 24.dp else 16.dp, vertical = 14.dp)
                            .widthIn(max = 560.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = "T",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = extColors.cinemaAccent
                            )
                            Text(
                                text = when (entry) {
                                    is CatalogEntry.Series -> "SERIES · ${entry.episodeCount} EPISODES"
                                    is CatalogEntry.Movie -> if (entry.hasMultipleVersions) {
                                        "MOVIE · ${entry.versionCount} QUALITIES"
                                    } else if (activeItem.partFileIds.size > 1) {
                                        "MOVIE · ${activeItem.partFileIds.size} PARTS"
                                    } else {
                                        "MOVIE"
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    letterSpacing = 2.8.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color.White.copy(alpha = 0.86f)
                            )
                        }

                        Text(
                            text = entry.displayTitle.uppercase(),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isWide) 34.sp else 26.sp,
                            lineHeight = if (isWide) 36.sp else 28.sp,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Metadata pills row
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val quality = SeriesGrouper.qualityLabel(activeItem)
                            Text(
                                text = if (activeItem.isDownloaded) "$quality · Offline Ready" else "$quality Stream",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = extColors.streamGreen
                            )
                            entry.year?.let { year ->
                                Text(
                                    text = year.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                            }
                            if (activeItem.durationSeconds > 0) {
                                Text(
                                    text = FormatUtils.formatDuration(activeItem.durationMs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                            if (activeItem.fileSizeBytes > 0L) {
                                Text(
                                    text = FormatUtils.formatBytes(activeItem.fileSizeBytes),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.78f)
                                )
                            }
                            if (activeItem.partFileIds.size > 1) {
                                Text(
                                    text = "${activeItem.partFileIds.size} Parts",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = extColors.badgeAmber
                                )
                            }
                        }

                        val synopsis = activeItem.caption.trim().ifBlank {
                            buildList {
                                if (activeItem.chatTitle.isNotBlank()) add("Source: ${activeItem.chatTitle}")
                                if (activeItem.fileName.isNotBlank()) add(activeItem.fileName)
                            }.joinToString(" · ")
                        }
                        if (synopsis.isNotBlank()) {
                            Text(
                                text = synopsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        // Action buttons
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val playLabel = when {
                                entry is CatalogEntry.Series -> {
                                    val badge = activeItem.episodeTag ?: "EP01"
                                    val q = SeriesGrouper.qualityLabel(activeItem)
                                    if (activeItem.resumePositionMs > 0L) "Resume $badge ($q)" else "Play $badge ($q)"
                                }
                                activeItem.resumePositionMs > 0L -> "Resume (${SeriesGrouper.qualityLabel(activeItem)})"
                                entry is CatalogEntry.Movie && entry.hasMultipleVersions -> "Play ${SeriesGrouper.qualityLabel(activeItem)}"
                                else -> "Play Now"
                            }
                            TvFocusPillButton(
                                text = playLabel,
                                icon = Icons.Filled.PlayArrow,
                                isPrimary = true,
                                onClick = {
                                    val queue = if (entry is CatalogEntry.Series) entry.episodes else defaultQueue
                                    onPlay(activeItem, queue, false)
                                },
                                modifier = Modifier
                                    .focusRequester(playFocusRequester)
                                    .testTag("details_play_button")
                            )

                            if (activeItem.resumePositionMs > 0L) {
                                TvFocusPillButton(
                                    text = "Start Over",
                                    icon = Icons.Filled.Replay,
                                    onClick = {
                                        val queue = if (entry is CatalogEntry.Series) entry.episodes else defaultQueue
                                        onPlay(activeItem, queue, true)
                                    },
                                    modifier = Modifier.testTag("details_start_over_button")
                                )
                            }

                            TvFocusPillButton(
                                text = when {
                                    activeItem.isDownloaded -> "Offline Ready"
                                    activeItem.isDownloading -> "Pause Download"
                                    else -> "Download"
                                },
                                icon = if (activeItem.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                                onClick = { onToggleDownload(activeItem) },
                                modifier = Modifier.testTag("details_download_button")
                            )

                            if (activeItem.isDownloaded || activeItem.downloadedBytes > 0L) {
                                TvFocusPillButton(
                                    text = "Delete Cache",
                                    icon = Icons.Filled.DeleteOutline,
                                    onClick = { onDeleteCache(activeItem.fileId) }
                                )
                            }
                        }
                    }
                }
            }

            // Movie Quality / File Versions Selector (when 2+ files/qualities exist)
            if (entry is CatalogEntry.Movie && entry.versions.size > 1) {
                item(key = "details_movie_versions") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (isWide) 24.dp else 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Available Qualities & Files (${entry.versions.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        entry.versions.forEach { version ->
                            val isSelected = version.stableKey == activeItem.stableKey
                            QualityVersionRow(
                                version = version,
                                isSelected = isSelected,
                                onSelect = { selectedMovieKey = version.stableKey },
                                onPlay = {
                                    selectedMovieKey = version.stableKey
                                    onPlay(version, defaultQueue, false)
                                },
                                onToggleDownload = { onToggleDownload(version) }
                            )
                        }
                    }
                }
            }

            // Series Episodes Selector (with per-episode quality picker when 2+ files exist for an episode!)
            if (entry is CatalogEntry.Series) {
                if (seasons.size > 1) {
                    item(key = "details_season_tabs") {
                        LazyRow(
                            modifier = Modifier
                                .focusRestorer()
                                .focusGroup(),
                            contentPadding = PaddingValues(
                                horizontal = if (isWide) 24.dp else 16.dp,
                                vertical = 10.dp
                            ),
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
                    }
                }

                item(key = "details_episodes_header") {
                    Text(
                        text = "Episodes (${visibleEpisodeGroups.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.padding(
                            horizontal = if (isWide) 24.dp else 16.dp,
                            vertical = 10.dp
                        )
                    )
                }

                itemsIndexed(
                    items = visibleEpisodeGroups,
                    key = { _, ep -> ep.key }
                ) { _, group ->
                    val chosenKey = selectedEpVersionKeys[group.key]
                    val chosenVersion = group.versions.firstOrNull { it.stableKey == chosenKey }
                        ?: group.resumeVersion
                        ?: group.primary

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isWide) 24.dp else 16.dp,
                                vertical = 4.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DetailsEpisodeRow(
                            group = group,
                            selectedVersion = chosenVersion,
                            onSelectVersion = { version ->
                                selectedEpVersionKeys = selectedEpVersionKeys + (group.key to version.stableKey)
                                selectedMovieKey = version.stableKey
                            },
                            onPlay = { version ->
                                selectedEpVersionKeys = selectedEpVersionKeys + (group.key to version.stableKey)
                                selectedMovieKey = version.stableKey
                                val epQueue = entry.episodeGroups.map { g ->
                                    if (g.key == group.key) version else g.resumeVersion ?: g.primary
                                }
                                onPlay(version, epQueue, false)
                            },
                            onToggleDownload = { onToggleDownload(chosenVersion) }
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun QualityVersionRow(
    version: TelegramMediaItem,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onPlay: () -> Unit,
    onToggleDownload: () -> Unit
) {
    val extColors = LocalTeleStreamColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color(0xFF212A3B)
            isSelected -> Color(0xFF171E2B)
            else -> Color(0xFF10141C)
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "versionRowBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            isSelected -> extColors.streamGreen
            else -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "versionRowBorder"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isFocused || isSelected) 2.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { if (isSelected) onPlay() else onSelect() }
            )
            .testTag("details_version_row_${version.stableKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = if (SeriesGrouper.qualityLabel(version) == "4K") extColors.badgeAmber else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = SeriesGrouper.qualityLabel(version),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (SeriesGrouper.qualityLabel(version) == "4K") Color.Black else Color.White,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = version.fileName.ifBlank { version.title },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (version.fileSizeBytes > 0L) add(FormatUtils.formatBytes(version.fileSizeBytes))
                    if (version.durationSeconds > 0) add(FormatUtils.formatDuration(version.durationMs))
                    if (version.partFileIds.size > 1) add("${version.partFileIds.size} parts")
                    if (version.chatTitle.isNotBlank()) add(version.chatTitle)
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
                icon = if (version.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                contentDescription = "Download version",
                isActive = version.isDownloading,
                tint = if (version.isDownloaded) extColors.streamGreen else Color.White.copy(alpha = 0.72f)
            )

            TvFocusIconButton(
                onClick = onPlay,
                icon = Icons.Filled.PlayArrow,
                contentDescription = stringResource(R.string.cd_play_media),
                isPrimary = isSelected || isFocused
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsEpisodeRow(
    group: SeriesEpisodeGroup,
    selectedVersion: TelegramMediaItem,
    onSelectVersion: (TelegramMediaItem) -> Unit,
    onPlay: (TelegramMediaItem) -> Unit,
    onToggleDownload: () -> Unit
) {
    val extColors = LocalTeleStreamColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) Color(0xFF1F2736) else Color(0xFF11161F),
        border = BorderStroke(if (isFocused) 2.dp else 1.dp, if (isFocused) Color.White else Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { onPlay(selectedVersion) }
            )
            .testTag("details_episode_row_${group.badge}")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        !selectedVersion.thumbnailPath.isNullOrBlank() -> File(selectedVersion.thumbnailPath)
                        !selectedVersion.posterUrl.isNullOrBlank() -> selectedVersion.posterUrl
                        else -> null
                    }
                    if (thumbModel != null) {
                        val context = LocalContext.current
                        val req = remember(thumbModel, context) {
                            ImageRequest.Builder(context)
                                .data(thumbModel)
                                .size(220, 124)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = req,
                            contentDescription = group.badge,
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
                    if (selectedVersion.resumePositionMs > 0L && selectedVersion.durationMs > 0L) {
                        val progress = (selectedVersion.resumePositionMs.toFloat() / selectedVersion.durationMs.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter),
                            color = extColors.cinemaAccent,
                            trackColor = Color.White.copy(alpha = 0.30f)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(color = extColors.cinemaAccent, shape = RoundedCornerShape(5.dp)) {
                            Text(
                                text = group.badge,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = SeriesGrouper.qualityLabel(selectedVersion),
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
                        text = selectedVersion.fileName.ifBlank { selectedVersion.title },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        if (selectedVersion.durationSeconds > 0) add(FormatUtils.formatDuration(selectedVersion.durationMs))
                        if (selectedVersion.fileSizeBytes > 0L) add(FormatUtils.formatBytes(selectedVersion.fileSizeBytes))
                        if (selectedVersion.partFileIds.size > 1) add("${selectedVersion.partFileIds.size} parts")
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
                    icon = if (selectedVersion.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                    contentDescription = "Download episode",
                    isActive = selectedVersion.isDownloading,
                    tint = if (selectedVersion.isDownloaded) extColors.streamGreen else Color.White.copy(alpha = 0.72f)
                )

                TvFocusIconButton(
                    onClick = { onPlay(selectedVersion) },
                    icon = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play_media),
                    isPrimary = isFocused
                )
            }

            // Inline quality selector pills underneath the episode whenever 2+ files/qualities exist
            if (group.hasMultipleVersions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 108.dp)
                ) {
                    group.versions.forEach { version ->
                        val isChosen = version.stableKey == selectedVersion.stableKey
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
