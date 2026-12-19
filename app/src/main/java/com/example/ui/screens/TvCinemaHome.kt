package com.example.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.MediaKind
import com.example.data.model.TelegramChatItem
import com.example.data.model.TelegramMediaItem
import com.example.ui.components.ChatChannelCard
import com.example.ui.components.MediaPosterCard
import com.example.ui.components.TvFocusPillButton
import com.example.ui.components.TvFocusPivotLayout
import com.example.ui.components.TvMotion
import com.example.ui.components.TvNavigationRail
import com.example.ui.components.TvRailDestination
import com.example.ui.theme.LocalTeleStreamColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TeleStreamTheme
import com.example.util.CatalogEntry
import com.example.util.FormatUtils
import com.example.util.SeriesGrouper
import java.io.File
import kotlinx.coroutines.delay

/**
 * Full-bleed obsidian Android TV cinema home layout:
 * right-shifted hero billboard with seamless black vignettes, crisp left-aligned metadata stack,
 * Continue Watching directly under the hero banner when history exists,
 * and a tight 2:3 portrait poster shelf where series episodes group under a single series poster.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvCinemaHomeLayout(
    userName: String,
    featuredMedia: List<TelegramMediaItem>,
    videoItems: List<TelegramMediaItem>,
    audioItems: List<TelegramMediaItem>,
    watchHistory: List<WatchHistoryEntity>,
    selectedChats: List<TelegramChatItem>,
    availableChats: List<TelegramChatItem>,
    isLoading: Boolean,
    onPlayMedia: (TelegramMediaItem, List<TelegramMediaItem>, Boolean) -> Unit,
    onInspectMedia: (TelegramMediaItem, String?) -> Unit,
    onOpenDetails: (CatalogEntry) -> Unit,
    onOpenSeries: (CatalogEntry.Series) -> Unit,
    onResumeHistory: (WatchHistoryEntity, Boolean) -> Unit,
    historyToMediaItem: (WatchHistoryEntity) -> TelegramMediaItem,
    onRemoveHistory: (String) -> Unit,
    onOpenChat: (TelegramChatItem) -> Unit,
    onTogglePinChat: (TelegramChatItem) -> Unit,
    onBrowseChannels: () -> Unit,
    onToggleDownload: (TelegramMediaItem) -> Unit,
    previewDrawables: Map<String, Int> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val rawShelfItems = remember(videoItems, featuredMedia) {
        if (videoItems.isNotEmpty()) videoItems else featuredMedia
    }
    val groupedShelf = remember(rawShelfItems) {
        SeriesGrouper.group(rawShelfItems)
    }
    var selectedShelfIndex by remember(groupedShelf.size) { mutableIntStateOf(0) }
    var displayedHeroIndex by remember(groupedShelf.size) { mutableIntStateOf(0) }
    val initialPosterFocusRequester = remember { FocusRequester() }
    var requestedInitialFocus by remember { mutableStateOf(false) }

    // Debounce hero artwork/metadata swaps so holding D-pad Left/Right stays silky smooth
    LaunchedEffect(selectedShelfIndex, groupedShelf.size) {
        if (groupedShelf.isEmpty()) return@LaunchedEffect
        val clamped = selectedShelfIndex.coerceIn(0, groupedShelf.lastIndex)
        if (clamped == displayedHeroIndex) return@LaunchedEffect
        delay(TvMotion.HeroDebounceMs)
        displayedHeroIndex = clamped
    }

    LaunchedEffect(groupedShelf.size) {
        if (!requestedInitialFocus && groupedShelf.isNotEmpty()) {
            requestedInitialFocus = true
            delay(48L)
            runCatching { initialPosterFocusRequester.requestFocus() }
        }
    }

    val activeEntry = groupedShelf.getOrNull(displayedHeroIndex.coerceIn(0, (groupedShelf.size - 1).coerceAtLeast(0)))
    val activeHeroItem = activeEntry?.representative
    val hasHistory = watchHistory.isNotEmpty()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight
        val isCompactHeight = viewportHeight < 460.dp
        val heroBandHeight = if (hasHistory) {
            (viewportHeight * 0.62f).coerceIn(248.dp, 420.dp)
        } else {
            viewportHeight.coerceIn(340.dp, 700.dp)
        }
        val maxPosterHeight = (viewportHeight * (if (isCompactHeight) 0.34f else 0.38f)).coerceIn(106.dp, 232.dp)
        val posterWidth = minOf(
            ((viewportWidth - 18.dp) / 6.75f).coerceIn(92.dp, 172.dp),
            maxPosterHeight / 1.36f
        )
        val posterHeight = posterWidth * 1.36f
        val historyCardWidth = if (isCompactHeight) 224.dp else 264.dp

        TvFocusPivotLayout(parentFraction = 0.16f) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentPadding = PaddingValues(bottom = 36.dp)
            ) {
            item(key = "tv_cinema_hero_stage") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroBandHeight)
                        .background(Color.Black)
                ) {
                    TvHeroBackdrop(
                        item = activeHeroItem,
                        previewDrawable = activeHeroItem?.let { previewDrawables[it.stableKey] },
                        modifier = Modifier
                            .fillMaxWidth(0.80f)
                            .fillMaxHeight(if (hasHistory) 1f else 0.82f)
                            .align(Alignment.TopEnd)
                    )

                    // Left-to-right vignette so hero text sits cleanly on obsidian black
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color.Black,
                                    0.22f to Color.Black.copy(alpha = 0.96f),
                                    0.40f to Color.Black.copy(alpha = 0.78f),
                                    0.60f to Color.Black.copy(alpha = 0.32f),
                                    0.85f to Color.Transparent
                                )
                            )
                    )

                    // Top/bottom vignette blending cleanly into the shelf below
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.48f),
                                    0.18f to Color.Transparent,
                                    0.58f to Color.Black.copy(alpha = 0.35f),
                                    0.82f to Color.Black.copy(alpha = 0.90f),
                                    1.0f to Color.Black
                                )
                            )
                    )

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = if (hasHistory) Arrangement.Bottom else Arrangement.SpaceBetween
                    ) {
                        TvHeroInfoOverlay(
                            entry = activeEntry,
                            userName = userName,
                            selectedChannelCount = selectedChats.size,
                            isLoading = isLoading,
                            compact = isCompactHeight || hasHistory,
                            onPlay = { entry ->
                                when (entry) {
                                    is CatalogEntry.Series -> {
                                        val target = entry.resumeEpisode ?: entry.episodes.first()
                                        onPlayMedia(target, entry.episodes, false)
                                    }
                                    is CatalogEntry.Movie -> onPlayMedia(entry.item, rawShelfItems, false)
                                }
                            },
                            onOpenEpisodes = { series -> onOpenDetails(series) },
                            onDetails = { item ->
                                activeEntry?.let(onOpenDetails) ?: onInspectMedia(item, null)
                            },
                            onBrowseChannels = onBrowseChannels,
                            modifier = Modifier
                                .padding(
                                    start = 18.dp,
                                    end = 28.dp,
                                    top = if (isCompactHeight) 12.dp else 24.dp,
                                    bottom = if (hasHistory) 14.dp else 0.dp
                                )
                                .widthIn(max = 460.dp)
                        )

                        // When history is empty, anchor the main poster row inside the hero stage
                        if (!hasHistory) {
                            if (groupedShelf.isNotEmpty()) {
                                TvShelfBlock(
                                    title = if (selectedChats.size == 1) {
                                        "Popular in ${selectedChats.first().title}"
                                    } else {
                                        "Popular on TeleStream"
                                    },
                                    entries = groupedShelf,
                                    selectedIndex = selectedShelfIndex,
                                    posterWidth = posterWidth,
                                    posterHeight = posterHeight,
                                    compact = isCompactHeight,
                                    previewDrawables = previewDrawables,
                                    onSelectIndex = { selectedShelfIndex = it },
                                    onEntryClick = { index, entry ->
                                        selectedShelfIndex = index
                                        displayedHeroIndex = index
                                        onOpenDetails(entry)
                                    },
                                    initialFocusRequester = initialPosterFocusRequester,
                                    modifier = Modifier.padding(bottom = if (isCompactHeight) 6.dp else 10.dp)
                                )
                            } else if (!isLoading) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 18.dp)
                                ) {
                                    Text(
                                        text = if (selectedChats.isEmpty()) {
                                            "Select Telegram channels to fill your cinema shelf."
                                        } else {
                                            "No recent movies or series found in your selected channels."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Continue Watching placed directly under the Hero Banner
            if (hasHistory) {
                item(key = "tv_history_row") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, start = 18.dp, end = 24.dp)
                    ) {
                        Text(
                            text = "Continue Watching",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isCompactHeight) 14.sp else 17.sp
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        TvFocusPivotLayout(parentFraction = 0.06f) {
                            LazyRow(
                                modifier = Modifier
                                    .focusRestorer()
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(watchHistory, key = { it.stableKey }) { entry ->
                                    ContinueWatchingCard(
                                        entry = entry,
                                        cardWidth = historyCardWidth,
                                        onPlay = { onResumeHistory(entry, false) },
                                        onDetails = {
                                            onInspectMedia(historyToMediaItem(entry), entry.stableKey)
                                        },
                                        onRemove = { onRemoveHistory(entry.stableKey) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (groupedShelf.isNotEmpty()) {
                    item(key = "tv_popular_below_history") {
                        TvShelfBlock(
                            title = if (selectedChats.size == 1) {
                                "Popular in ${selectedChats.first().title}"
                            } else {
                                "Movies & Series"
                            },
                            entries = groupedShelf,
                            selectedIndex = selectedShelfIndex,
                            posterWidth = posterWidth,
                            posterHeight = posterHeight,
                            compact = isCompactHeight,
                            previewDrawables = previewDrawables,
                            onSelectIndex = { selectedShelfIndex = it },
                            onEntryClick = { index, entry ->
                                selectedShelfIndex = index
                                displayedHeroIndex = index
                                onOpenDetails(entry)
                            },
                            initialFocusRequester = initialPosterFocusRequester,
                            modifier = Modifier.padding(top = 24.dp)
                        )
                    }
                }
            }

            if (selectedChats.isNotEmpty()) {
                item(key = "tv_selected_channels") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp, start = 18.dp, end = 24.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader(title = "Selected Channels", count = selectedChats.size)
                            TvFocusPillButton(text = "Manage", onClick = onBrowseChannels)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        TvFocusPivotLayout(parentFraction = 0.06f) {
                            LazyRow(
                                modifier = Modifier
                                    .focusRestorer()
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(selectedChats, key = { it.chatId }) { chat ->
                                    ChatChannelCard(
                                        chat = chat,
                                        onClick = { onOpenChat(chat) },
                                        onTogglePin = { onTogglePinChat(chat) },
                                        modifier = Modifier.width(300.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (availableChats.isNotEmpty() && !isLoading) {
                item(key = "tv_available_channels") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp, start = 18.dp, end = 24.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader(title = "Select Telegram Channels", count = availableChats.size)
                            TvFocusPillButton(text = "See All", onClick = onBrowseChannels)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        TvFocusPivotLayout(parentFraction = 0.06f) {
                            LazyRow(
                                modifier = Modifier
                                    .focusRestorer()
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(availableChats.take(15), key = { it.chatId }) { chat ->
                                    ChatChannelCard(
                                        chat = chat,
                                        onClick = { onTogglePinChat(chat) },
                                        onTogglePin = { onTogglePinChat(chat) },
                                        modifier = Modifier.width(300.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (audioItems.isNotEmpty()) {
                item(key = "tv_audio_row") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp, start = 18.dp, end = 24.dp)
                    ) {
                        SectionHeader(title = "Music & Audio Streams", count = audioItems.size)
                        Spacer(modifier = Modifier.height(12.dp))
                        TvFocusPivotLayout(parentFraction = 0.06f) {
                            LazyRow(
                                modifier = Modifier
                                    .focusRestorer()
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(audioItems, key = { it.stableKey }) { audio ->
                                    MediaPosterCard(
                                        item = audio,
                                        onPlayClick = { onPlayMedia(audio, audioItems, false) },
                                        onDetailsClick = { onInspectMedia(audio, null) },
                                        onDownloadClick = { onToggleDownload(audio) },
                                        usePortraitPoster = false,
                                        modifier = Modifier.width(260.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvShelfBlock(
    title: String,
    entries: List<CatalogEntry>,
    selectedIndex: Int,
    posterWidth: Dp,
    posterHeight: Dp,
    compact: Boolean,
    previewDrawables: Map<String, Int>,
    onSelectIndex: (Int) -> Unit,
    onEntryClick: (Int, CatalogEntry) -> Unit,
    initialFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val safeSelectedIndex = selectedIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0))

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 14.sp else 17.sp
            ),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 18.dp, bottom = 8.dp)
        )

        TvFocusPivotLayout(parentFraction = 0.06f) {
            LazyRow(
                modifier = Modifier
                    .focusRestorer { initialFocusRequester ?: FocusRequester.Default }
                    .focusGroup(),
                contentPadding = PaddingValues(start = 18.dp, end = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(
                    items = entries,
                    key = { _, entry -> entry.key }
                ) { index, entry ->
                    val isSelected = index == safeSelectedIndex
                    TvCinemaPosterTile(
                        entry = entry,
                        isSelected = isSelected,
                        width = posterWidth,
                        height = posterHeight,
                        previewDrawable = previewDrawables[entry.representative.stableKey],
                        onFocused = { onSelectIndex(index) },
                        onClick = { onEntryClick(index, entry) },
                        modifier = if (initialFocusRequester != null && index == safeSelectedIndex) {
                            Modifier.focusRequester(initialFocusRequester)
                        } else Modifier
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHeroBackdrop(
    item: TelegramMediaItem?,
    @DrawableRes previewDrawable: Int?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Crossfade(
        targetState = Pair(item?.stableKey, previewDrawable),
        animationSpec = tween(durationMillis = TvMotion.HeroCrossfadeMs),
        label = "tvHeroBackdropCrossfade",
        modifier = modifier
    ) { (_, drawableRes) ->
        when {
            drawableRes != null -> {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = item?.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            item != null -> {
                val model: Any? = when {
                    !item.posterUrl.isNullOrBlank() -> item.posterUrl
                    !item.thumbnailPath.isNullOrBlank() -> File(item.thumbnailPath)
                    else -> null
                }
                if (model != null) {
                    val req = remember(model) {
                        ImageRequest.Builder(context)
                            .data(model)
                            .size(960, 540)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_cinema_hero),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            else -> {
                Image(
                    painter = painterResource(id = R.drawable.img_cinema_hero),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun TvHeroInfoOverlay(
    entry: CatalogEntry?,
    userName: String,
    selectedChannelCount: Int,
    isLoading: Boolean,
    compact: Boolean,
    onPlay: (CatalogEntry) -> Unit,
    onOpenEpisodes: (CatalogEntry.Series) -> Unit,
    onDetails: (TelegramMediaItem) -> Unit,
    onBrowseChannels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalTeleStreamColors.current
    val item = entry?.representative

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = "T",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 16.sp else 22.sp,
                color = extColors.cinemaAccent
            )
            Text(
                text = when {
                    entry == null -> "CINEMA"
                    entry is CatalogEntry.Series -> "SERIES · ${entry.episodeCount} EPISODES"
                    item?.mediaKind == MediaKind.AUDIO -> "AUDIO"
                    !item?.episodeTag.isNullOrBlank() -> "SERIES"
                    (item?.partFileIds?.size ?: 0) > 1 -> "MOVIE · ${item?.partFileIds?.size} PARTS"
                    else -> "MOVIE"
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 3.2.sp,
                    fontSize = if (compact) 10.sp else 12.sp
                ),
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1
            )
        }

        if (entry == null || item == null) {
            Text(
                text = "TELESTREAM",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 28.sp else 44.sp,
                lineHeight = if (compact) 30.sp else 46.sp,
                letterSpacing = (-1.0).sp,
                color = Color.White
            )
            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Text(
                        text = "Scanning your Telegram channels...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            } else {
                Text(
                    text = if (selectedChannelCount == 0) "Welcome, $userName" else "Ready to Stream",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
                Text(
                    text = "Pick Telegram channels to showcase movies, series, and split archives right on your TV home screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = if (compact) 2 else 3
                )
                Spacer(modifier = Modifier.height(if (compact) 2.dp else 4.dp))
                TvFocusPillButton(
                    text = "Select Channels",
                    icon = Icons.Filled.Forum,
                    isPrimary = true,
                    onClick = onBrowseChannels,
                    modifier = Modifier.testTag("tv_hero_select_channels")
                )
            }
            return
        }

        Text(
            text = entry.displayTitle.uppercase(),
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) 26.sp else 44.sp,
            lineHeight = if (compact) 28.sp else 46.sp,
            letterSpacing = (-0.8).sp,
            color = Color.White,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val highlightLabel = when {
                item.isDownloaded -> "Offline Ready"
                !item.resolutionLabel.isNullOrBlank() -> "${item.resolutionLabel} Stream"
                else -> "Instant Stream"
            }
            Text(
                text = highlightLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                color = extColors.streamGreen
            )
            entry.year?.let { year ->
                Text(
                    text = year.toString(),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
            val trailingMeta = when {
                entry is CatalogEntry.Series -> {
                    val tags = entry.episodes.mapNotNull { it.episodeTag }
                    if (tags.size >= 2) "${tags.first()} – ${tags.last()}" else "${entry.episodeCount} Episodes"
                }
                item.partFileIds.size > 1 -> "${item.partFileIds.size} Parts"
                !item.episodeTag.isNullOrBlank() -> item.episodeTag
                item.durationSeconds > 0 -> FormatUtils.formatDuration(item.durationMs)
                item.fileSizeBytes > 0L -> FormatUtils.formatBytes(item.fileSizeBytes)
                else -> null
            }
            if (!trailingMeta.isNullOrBlank()) {
                Text(
                    text = trailingMeta,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
        }

        val calloutText = when (entry) {
            is CatalogEntry.Series -> {
                val target = entry.resumeEpisode ?: entry.episodes.first()
                val badge = SeriesGrouper.formatEpisodeBadge(target, entry.episodes.indexOf(target))
                if (target.resumePositionMs > 0L) "Resume $badge" else "Watch $badge Now"
            }
            is CatalogEntry.Movie -> when {
                item.resumePositionMs > 0L -> "Resume at ${FormatUtils.formatDuration(item.resumePositionMs)}"
                item.partFileIds.size > 1 -> "Watch Full Movie Now"
                else -> "Watch Now"
            }
        }
        Text(
            text = calloutText,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 13.sp else 18.sp
            ),
            color = Color.White,
            maxLines = 1
        )

        val description = item.caption.trim().ifBlank {
            when (entry) {
                is CatalogEntry.Series -> {
                    val epList = entry.episodes.take(4).mapIndexed { i, ep ->
                        SeriesGrouper.formatEpisodeBadge(ep, i)
                    }.joinToString(", ")
                    val more = if (entry.episodeCount > 4) " +${entry.episodeCount - 4} more" else ""
                    "Episodes: $epList$more${if (item.chatTitle.isNotBlank()) " · ${item.chatTitle}" else ""}"
                }
                is CatalogEntry.Movie -> buildList {
                    if (item.chatTitle.isNotBlank()) add("From ${item.chatTitle}")
                    if (item.fileSizeBytes > 0L) add(FormatUtils.formatBytes(item.fileSizeBytes))
                    if (item.partFileIds.size > 1) add("${item.partFileIds.size} seamless archive parts")
                    else if (item.fileName.isNotBlank()) add(item.fileName)
                }.joinToString(" · ")
            }
        }
        if (description.isNotBlank()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (compact) 11.sp else 13.sp,
                    lineHeight = if (compact) 15.sp else 19.sp
                ),
                color = Color.White.copy(alpha = 0.80f),
                maxLines = if (compact) 1 else 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 2.dp)
        ) {
            TvFocusPillButton(
                text = when (entry) {
                    is CatalogEntry.Series -> {
                        val target = entry.resumeEpisode ?: entry.episodes.first()
                        val badge = SeriesGrouper.formatEpisodeBadge(target, entry.episodes.indexOf(target))
                        if (target.resumePositionMs > 0L) "Resume $badge" else "Play $badge"
                    }
                    is CatalogEntry.Movie -> if (item.resumePositionMs > 0L) "Resume" else "Play"
                },
                icon = Icons.Filled.PlayArrow,
                isPrimary = true,
                onClick = { onPlay(entry) },
                modifier = Modifier.testTag("tv_hero_play_button")
            )
            if (entry is CatalogEntry.Series) {
                TvFocusPillButton(
                    text = "Episodes (${entry.episodeCount})",
                    icon = Icons.Filled.VideoLibrary,
                    onClick = { onOpenEpisodes(entry) },
                    modifier = Modifier.testTag("tv_hero_episodes_button")
                )
            } else {
                TvFocusPillButton(
                    text = "Details",
                    icon = Icons.Filled.Info,
                    onClick = { onDetails(item) },
                    modifier = Modifier.testTag("tv_hero_details_button")
                )
            }
        }
    }
}

@Composable
private fun TvCinemaPosterTile(
    entry: CatalogEntry,
    isSelected: Boolean,
    width: Dp,
    height: Dp,
    @DrawableRes previewDrawable: Int?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = entry.representative
    val extColors = LocalTeleStreamColors.current
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val highlighted = isFocused || isSelected

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused()
    }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else if (isSelected) 1.02f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "tvPosterScale"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            isSelected -> Color.White.copy(alpha = 0.92f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "tvPosterBorder"
    )

    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .testTag("tv_poster_${entry.key}")
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            shape = RoundedCornerShape(3.dp),
            color = Color(0xFF141820),
            border = if (highlighted) BorderStroke(2.5.dp, borderColor) else null
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    previewDrawable != null -> {
                        Image(
                            painter = painterResource(id = previewDrawable),
                            contentDescription = entry.displayTitle,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        val imageModel: Any? = when {
                            !item.posterUrl.isNullOrBlank() -> item.posterUrl
                            !item.thumbnailPath.isNullOrBlank() -> File(item.thumbnailPath)
                            else -> null
                        }
                        if (imageModel != null) {
                            val req = remember(imageModel) {
                                ImageRequest.Builder(context)
                                    .data(imageModel)
                                    .size(280, 420)
                                    .crossfade(false)
                                    .build()
                            }
                            AsyncImage(
                                model = req,
                                contentDescription = entry.displayTitle,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFF202634), Color(0xFF0A0D14))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = entry.displayTitle.uppercase(),
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))
                            )
                        )
                )

                Text(
                    text = "T",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = extColors.cinemaAccent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 7.dp, top = 4.dp)
                )

                // Right-side badge: episode count for Series, quality count for multi-version Movie, or part count for split Movie
                if (entry is CatalogEntry.Series) {
                    Surface(
                        color = extColors.cinemaAccent.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(3.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    ) {
                        Text(
                            text = "${entry.episodeCount} EPS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                } else if (entry is CatalogEntry.Movie && entry.hasMultipleVersions) {
                    Surface(
                        color = extColors.badgeAmber.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(3.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    ) {
                        Text(
                            text = "${entry.versionCount} QUALS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            ),
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                } else if (item.partFileIds.size > 1) {
                    Surface(
                        color = extColors.badgeAmber.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(3.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    ) {
                        Text(
                            text = "${item.partFileIds.size}P",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            ),
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                Text(
                    text = entry.displayTitle.uppercase(),
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 7.dp, vertical = 7.dp)
                )

                if (item.resumePositionMs > 0L && item.durationMs > 0L) {
                    val progress = (item.resumePositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.BottomCenter),
                        color = extColors.cinemaAccent,
                        trackColor = Color.White.copy(alpha = 0.30f)
                    )
                }
            }
        }

        // Reserved constant-height action strip so moving D-pad focus causes zero vertical relayout jank
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .graphicsLayer { alpha = if (highlighted) 1f else 0f }
                .background(Color.White)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (entry is CatalogEntry.Series) Icons.Filled.VideoLibrary else Icons.Filled.PlayArrow,
                contentDescription = if (entry is CatalogEntry.Series) "Open episodes" else stringResource(R.string.cd_play_media),
                tint = Color(0xFF090C12),
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = when {
                    entry is CatalogEntry.Series -> "${entry.episodeCount} Episodes"
                    item.resumePositionMs > 0L -> "Resume"
                    else -> "Play Now"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                ),
                color = Color(0xFF090C12),
                maxLines = 1
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Android TV Compose Preview (Sample data exists strictly for IDE preview)
// -----------------------------------------------------------------------------

@Preview(
    name = "Android TV Home (16:9)",
    widthDp = 960,
    heightDp = 540,
    showBackground = true,
    backgroundColor = 0xFF000000
)
@Composable
private fun TvCinemaHomePreview() {
    val sampleItems = remember { previewSampleMovies() }
    val sampleHistory = remember {
        listOf(
            WatchHistoryEntity(
                stableKey = "1001_2",
                chatId = 1001L,
                messageId = 2L,
                fileId = 105,
                title = "Orbital Drift",
                chatTitle = "4K Vault",
                mediaKind = "VIDEO",
                durationMs = 6_900_000L,
                positionMs = 2_340_000L,
                fileSizeBytes = 3_200_000_000L,
                thumbnailPath = null,
                posterUrl = null,
                mimeType = "video/x-matroska",
                width = 1920,
                height = 1080,
                lastWatchedAt = System.currentTimeMillis()
            )
        )
    }
    val previewDrawables = remember(sampleItems) {
        mapOf(
            sampleItems[0].stableKey to R.drawable.img_cinema_hero,
            sampleItems[1].stableKey to R.drawable.img_tv_banner,
            sampleItems[2].stableKey to R.drawable.img_empty_vault,
            sampleItems[3].stableKey to R.drawable.img_cinema_hero,
            sampleItems[6].stableKey to R.drawable.img_tv_banner
        )
    }

    TeleStreamTheme {
        Row(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            TvNavigationRail(
                destinations = listOf(
                    TvRailDestination("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, true, "nav_home") {},
                    TvRailDestination("channels", R.string.nav_channels, Icons.Filled.Forum, Icons.Outlined.Forum, false, "nav_channels") {},
                    TvRailDestination("downloads", R.string.nav_downloads, Icons.Filled.Download, Icons.Outlined.Download, false, "nav_downloads") {},
                    TvRailDestination("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, false, "nav_settings") {}
                ),
                isRefreshing = false,
                onSearchClick = {},
                onRefreshClick = {},
                showRightFade = true
            )
            TvCinemaHomeLayout(
                userName = "Cinema",
                featuredMedia = sampleItems,
                videoItems = sampleItems,
                audioItems = emptyList(),
                watchHistory = sampleHistory,
                selectedChats = emptyList(),
                availableChats = emptyList(),
                isLoading = false,
                onPlayMedia = { _, _, _ -> },
                onInspectMedia = { _, _ -> },
                onOpenDetails = {},
                onOpenSeries = {},
                onResumeHistory = { _, _ -> },
                historyToMediaItem = { sampleItems.first() },
                onRemoveHistory = {},
                onOpenChat = {},
                onTogglePinChat = {},
                onBrowseChannels = {},
                onToggleDownload = {},
                previewDrawables = previewDrawables,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun previewSampleMovies(): List<TelegramMediaItem> = listOf(
    TelegramMediaItem(1001L, 1L, 101, "prev_1", "Crimson Heist", "Crimson.Heist.2024.2160p.zip.001", "video/x-matroska", MediaKind.VIDEO, 7860, height = 2160, fileSizeBytes = 6_400_000_000L, matchedTitle = "Crimson Heist", matchedYear = 2024, chatTitle = "4K Vault", caption = "Four seamless archive parts ready for instant cinema playback.", partFileIds = listOf(101, 102, 103, 104)),
    TelegramMediaItem(1001L, 2L, 105, "prev_2", "Orbital Drift", "Orbital.Drift.2025.1080p.mkv", "video/x-matroska", MediaKind.VIDEO, 6900, height = 1080, fileSizeBytes = 3_200_000_000L, matchedTitle = "Orbital Drift", matchedYear = 2025, chatTitle = "4K Vault"),
    TelegramMediaItem(1001L, 3L, 106, "prev_3", "Midnight Harbor", "Midnight.Harbor.2023.1080p.mp4", "video/mp4", MediaKind.VIDEO, 6120, height = 1080, fileSizeBytes = 2_400_000_000L, matchedTitle = "Midnight Harbor", matchedYear = 2023, chatTitle = "Cinema Club"),
    TelegramMediaItem(1001L, 4L, 107, "prev_4", "Neon Signals", "Neon.Signals.S01E01.1080p.mkv", "video/x-matroska", MediaKind.VIDEO, 3240, height = 1080, episodeTag = "S01E01", matchedTitle = "Neon Signals", matchedYear = 2024, chatTitle = "Series Hub"),
    TelegramMediaItem(1001L, 5L, 108, "prev_5", "Neon Signals", "Neon.Signals.S01E02.1080p.mkv", "video/x-matroska", MediaKind.VIDEO, 3180, height = 1080, episodeTag = "S01E02", matchedTitle = "Neon Signals", matchedYear = 2024, chatTitle = "Series Hub"),
    TelegramMediaItem(1001L, 6L, 109, "prev_6", "Neon Signals", "Neon.Signals.S01E03.1080p.mkv", "video/x-matroska", MediaKind.VIDEO, 3420, height = 1080, episodeTag = "S01E03", matchedTitle = "Neon Signals", matchedYear = 2024, chatTitle = "Series Hub"),
    TelegramMediaItem(1001L, 7L, 110, "prev_7", "Glass Meridian", "Glass.Meridian.2022.1080p.mkv", "video/x-matroska", MediaKind.VIDEO, 7020, height = 1080, matchedTitle = "Glass Meridian", matchedYear = 2022, chatTitle = "Cinema Club")
)
