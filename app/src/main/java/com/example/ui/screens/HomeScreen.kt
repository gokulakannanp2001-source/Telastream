package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.MediaKind
import com.example.data.model.TelegramChatItem
import com.example.data.model.TelegramMediaItem
import com.example.ui.components.AppleTvHeroShowcase
import com.example.ui.components.ChatChannelCard
import com.example.ui.components.MediaDetailsDialog
import com.example.ui.components.MediaPosterCard
import com.example.ui.components.SeriesEpisodesDialog
import com.example.ui.components.TvFocusIconButton
import com.example.ui.components.TvFocusPillButton
import com.example.ui.components.TvMotion
import com.example.ui.components.isTelevisionDevice
import com.example.util.CatalogEntry
import com.example.util.FormatUtils
import com.example.util.SeriesGrouper
import java.io.File

@Composable
fun HomeScreen(
    userName: String,
    featuredMedia: List<TelegramMediaItem>,
    watchHistory: List<WatchHistoryEntity>,
    selectedChats: List<TelegramChatItem>,
    availableChats: List<TelegramChatItem>,
    isLoading: Boolean,
    useTvLayout: Boolean,
    onRefresh: () -> Unit,
    onPlayMedia: (TelegramMediaItem, List<TelegramMediaItem>, Boolean) -> Unit,
    onOpenDetails: (CatalogEntry) -> Unit,
    onResumeHistory: (WatchHistoryEntity, Boolean) -> Unit,
    historyToMediaItem: (WatchHistoryEntity) -> TelegramMediaItem,
    onRemoveHistory: (String) -> Unit,
    onOpenChat: (TelegramChatItem) -> Unit,
    onTogglePinChat: (TelegramChatItem) -> Unit,
    onBrowseChannels: () -> Unit,
    onToggleDownload: (TelegramMediaItem) -> Unit,
    onDeleteCache: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var spotlightIndex by remember { mutableIntStateOf(0) }
    var inspectedMedia by remember { mutableStateOf<TelegramMediaItem?>(null) }
    var inspectedHistoryKey by remember { mutableStateOf<String?>(null) }
    var activeSeriesKey by remember { mutableStateOf<String?>(null) }

    val selectedChatIds = remember(selectedChats) { selectedChats.map { it.chatId }.toSet() }
    val filteredWatchHistory = remember(watchHistory, selectedChatIds) {
        watchHistory.filter { it.chatId in selectedChatIds }
    }
    val spotlightItems = remember(featuredMedia) { featuredMedia.take(5) }
    val videoItems = remember(featuredMedia) { featuredMedia.filter { it.mediaKind == MediaKind.VIDEO } }
    val groupedVideoEntries = remember(videoItems) { SeriesGrouper.group(videoItems) }
    val audioItems = remember(featuredMedia) { featuredMedia.filter { it.mediaKind == MediaKind.AUDIO } }

    val liveActiveSeries = remember(activeSeriesKey, groupedVideoEntries) {
        activeSeriesKey?.let { key ->
            groupedVideoEntries.firstOrNull { it.key == key } as? CatalogEntry.Series
        }
    }

    val liveInspectedMedia = remember(inspectedMedia, featuredMedia) {
        inspectedMedia?.let { current ->
            featuredMedia.firstOrNull { it.stableKey == current.stableKey } ?: current
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTv = isTelevisionDevice()
        val useCinemaTvHome = useTvLayout || isTv || maxWidth >= 640.dp
        val cardWidth = when {
            isTv || maxWidth >= 900.dp -> 290.dp
            maxWidth >= 600.dp -> 260.dp
            else -> 236.dp
        }
        val posterWidth = when {
            isTv || maxWidth >= 900.dp -> 190.dp
            maxWidth >= 600.dp -> 174.dp
            else -> 156.dp
        }

        if (useCinemaTvHome) {
            TvCinemaHomeLayout(
                userName = userName,
                featuredMedia = featuredMedia,
                videoItems = videoItems,
                audioItems = audioItems,
                watchHistory = filteredWatchHistory,
                selectedChats = selectedChats,
                availableChats = availableChats,
                isLoading = isLoading,
                onPlayMedia = onPlayMedia,
                onInspectMedia = { item, historyKey ->
                    inspectedHistoryKey = historyKey
                    inspectedMedia = item
                },
                onOpenDetails = onOpenDetails,
                onOpenSeries = { series -> onOpenDetails(series) },
                onResumeHistory = onResumeHistory,
                historyToMediaItem = historyToMediaItem,
                onRemoveHistory = onRemoveHistory,
                onOpenChat = onOpenChat,
                onTogglePinChat = onTogglePinChat,
                onBrowseChannels = onBrowseChannels,
                onToggleDownload = onToggleDownload
            )
            return@BoxWithConstraints
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (!useTvLayout && !isTv && maxWidth < 640.dp) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TeleStream",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        TvFocusIconButton(
                            onClick = onRefresh,
                            icon = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh),
                            modifier = Modifier.testTag("home_refresh_button")
                        )
                    }
                }
            }
            item {
                AppleTvHeroShowcase(
                    featuredItems = spotlightItems,
                    selectedIndex = spotlightIndex,
                    selectedChannelCount = selectedChats.size,
                    isLoading = isLoading,
                    onSelectIndex = { spotlightIndex = it },
                    onPlayClick = { item -> onPlayMedia(item, featuredMedia, false) },
                    onDetailsClick = { item ->
                        inspectedHistoryKey = null
                        inspectedMedia = item
                    },
                    onDownloadClick = onToggleDownload,
                    onBrowseChannels = onBrowseChannels
                )
            }

            if (filteredWatchHistory.isNotEmpty()) {
                item {
                    SectionHeader(title = "Up Next • Continue Watching", count = filteredWatchHistory.size)
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(filteredWatchHistory, key = { it.stableKey }) { entry ->
                            ContinueWatchingCard(
                                entry = entry,
                                cardWidth = cardWidth,
                                onPlay = { onResumeHistory(entry, false) },
                                onDetails = {
                                    inspectedHistoryKey = entry.stableKey
                                    inspectedMedia = historyToMediaItem(entry)
                                },
                                onRemove = { onRemoveHistory(entry.stableKey) }
                            )
                        }
                    }
                }
            }

            if (selectedChats.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(title = "Selected Channels", count = selectedChats.size)
                        TvFocusPillButton(
                            text = "Manage",
                            onClick = onBrowseChannels
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(selectedChats, key = { it.chatId }) { chat ->
                            ChatChannelCard(
                                chat = chat,
                                onClick = { onOpenChat(chat) },
                                onTogglePin = { onTogglePinChat(chat) },
                                modifier = Modifier.width(if (isTv) 320.dp else 290.dp)
                            )
                        }
                    }
                }
            } else if (availableChats.isNotEmpty() && !isLoading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(title = "Select Telegram Channels", count = availableChats.size)
                        TvFocusPillButton(
                            text = "See All",
                            onClick = onBrowseChannels
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tap the check button on channels below to include their media on Home",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(availableChats.take(15), key = { it.chatId }) { chat ->
                            ChatChannelCard(
                                chat = chat,
                                onClick = { onTogglePinChat(chat) },
                                onTogglePin = { onTogglePinChat(chat) },
                                modifier = Modifier.width(if (isTv) 320.dp else 290.dp)
                            )
                        }
                    }
                }
            }

            if (groupedVideoEntries.isNotEmpty()) {
                item {
                    SectionHeader(title = "Movies & Series", count = groupedVideoEntries.size)
                    Spacer(modifier = Modifier.height(12.dp))
                    val rows = groupedVideoEntries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                pair.forEach { entry ->
                                    val rep = entry.representative
                                    MediaPosterCard(
                                        item = rep,
                                        seriesBadgeText = when {
                                            entry is CatalogEntry.Series -> "${entry.episodeCount} EPS"
                                            entry is CatalogEntry.Movie && entry.hasMultipleVersions -> "${entry.versionCount} QUALS"
                                            else -> null
                                        },
                                        onPlayClick = { onOpenDetails(entry) },
                                        onDetailsClick = { onOpenDetails(entry) },
                                        onDownloadClick = { onToggleDownload(rep) },
                                        usePortraitPoster = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (audioItems.isNotEmpty()) {
                item {
                    SectionHeader(title = "Music & Audio Streams", count = audioItems.size)
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(audioItems, key = { it.stableKey }) { audio ->
                            MediaPosterCard(
                                item = audio,
                                onPlayClick = { onPlayMedia(audio, audioItems, false) },
                                onDetailsClick = {
                                    inspectedHistoryKey = null
                                    inspectedMedia = audio
                                },
                                onDownloadClick = { onToggleDownload(audio) },
                                usePortraitPoster = false,
                                modifier = Modifier.width(cardWidth)
                            )
                        }
                    }
                }
            }

            if (featuredMedia.isEmpty() && isLoading) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp,
                                color = Color.White
                            )
                            Text(
                                text = "Scanning selected Telegram channels for videos & audio...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White
                            )
                        }
                    }
                }
            } else if (featuredMedia.isEmpty() && !isLoading) {
                item {
                    EmptyMediaVaultCard(
                        title = if (selectedChats.isEmpty()) {
                            "Welcome, $userName — No Channels Selected"
                        } else {
                            "No Media Indexed in Selected Channels"
                        },
                        subtitle = if (selectedChats.isEmpty()) {
                            "Select one or more Telegram channels so only their movies, series, and audio appear on Home."
                        } else {
                            "Your selected channels don't have recent video or audio files yet. Open Channels to pick more sources."
                        },
                        onAction = onBrowseChannels,
                        actionLabel = "Select Channels"
                    )
                }
            }
        }
    }

    if (liveActiveSeries != null) {
        SeriesEpisodesDialog(
            series = liveActiveSeries,
            onPlayEpisode = onPlayMedia,
            onToggleDownload = onToggleDownload,
            onDismiss = { activeSeriesKey = null }
        )
    }

    if (liveInspectedMedia != null) {
        MediaDetailsDialog(
            item = liveInspectedMedia,
            onPlay = { onPlayMedia(liveInspectedMedia, featuredMedia.ifEmpty { listOf(liveInspectedMedia) }, false) },
            onStartOver = { onPlayMedia(liveInspectedMedia, featuredMedia.ifEmpty { listOf(liveInspectedMedia) }, true) },
            onToggleDownload = { onToggleDownload(liveInspectedMedia) },
            onDeleteCache = { onDeleteCache(liveInspectedMedia.fileId) },
            onRemoveHistory = inspectedHistoryKey?.let { key ->
                { onRemoveHistory(key) }
            },
            onDismiss = {
                inspectedMedia = null
                inspectedHistoryKey = null
            }
        )
    }
}

@Composable
internal fun SectionHeader(title: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White
        )
        if (count > 0) {
            Surface(
                color = Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ContinueWatchingCard(
    entry: WatchHistoryEntity,
    cardWidth: androidx.compose.ui.unit.Dp,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onRemove: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "historyCardScale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "historyCardBorder"
    )

    val context = LocalContext.current

    Column(modifier = Modifier.width(cardWidth)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onPlay
                )
                .testTag("history_card_${entry.stableKey}"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = if (isFocused) Color(0xFF263044) else MaterialTheme.colorScheme.surfaceContainer
            ),
            border = BorderStroke(if (isFocused) 3.dp else 1.dp, borderColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                val historyImageModel: Any? = when {
                    !entry.thumbnailPath.isNullOrBlank() -> File(entry.thumbnailPath)
                    !entry.posterUrl.isNullOrBlank() -> entry.posterUrl
                    else -> null
                }
                val imageRequest = remember(historyImageModel) {
                    if (historyImageModel == null) null
                    else {
                        ImageRequest.Builder(context)
                            .data(historyImageModel)
                            .size(320, 180)
                            .crossfade(false)
                            .build()
                    }
                }
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF1A2233),
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    )
                                )
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )

                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = if (isFocused) 0.96f else 0.82f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_media),
                        tint = Color(0xFF090C12),
                        modifier = Modifier.padding(10.dp)
                    )
                }

                val remainingMs = (entry.durationMs - entry.positionMs).coerceAtLeast(0L)
                if (remainingMs > 0L) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${FormatUtils.formatDuration(remainingMs)} left",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                val progress = if (entry.durationMs > 0L) {
                    (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .align(Alignment.BottomCenter),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, start = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isFocused) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Resume at ${FormatUtils.formatDuration(entry.positionMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            TvFocusIconButton(
                onClick = onDetails,
                icon = Icons.Filled.Info,
                contentDescription = stringResource(R.string.cd_media_details),
                tint = Color.White.copy(alpha = 0.78f),
                sizeDp = 48
            )
            Spacer(modifier = Modifier.width(4.dp))
            TvFocusIconButton(
                onClick = onRemove,
                icon = Icons.Filled.Close,
                contentDescription = "Remove from history",
                tint = Color.White.copy(alpha = 0.78f),
                sizeDp = 48
            )
        }
    }
}

@Composable
fun EmptyMediaVaultCard(
    title: String,
    subtitle: String,
    onAction: (() -> Unit)? = null,
    actionLabel: String = "Browse Channels"
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_vault),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(200.dp)
                    .height(140.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onAction != null) {
                Spacer(modifier = Modifier.height(18.dp))
                TvFocusPillButton(
                    text = actionLabel,
                    icon = Icons.Filled.PlayArrow,
                    isPrimary = true,
                    onClick = onAction
                )
            }
        }
    }
}
