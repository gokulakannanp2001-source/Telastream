package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ChatCategory
import com.example.data.model.MediaFilter
import com.example.data.model.TelegramChatItem
import com.example.data.model.TelegramMediaItem
import com.example.ui.components.ChatChannelCard
import com.example.ui.components.MediaDetailsDialog
import com.example.ui.components.MediaPosterCard
import com.example.ui.components.SeriesEpisodesDialog
import com.example.ui.components.TvFocusIconButton
import com.example.ui.components.TvFocusPillButton
import com.example.ui.components.TvFocusPivotLayout
import com.example.util.CatalogEntry
import com.example.util.SeriesGrouper

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChannelsScreen(
    chats: List<TelegramChatItem>,
    selectedCategory: ChatCategory?,
    selectedCount: Int,
    isLoading: Boolean,
    onSelectCategory: (ChatCategory?) -> Unit,
    onRefresh: () -> Unit,
    onClearSelected: () -> Unit,
    onOpenChat: (TelegramChatItem) -> Unit,
    onTogglePin: (TelegramChatItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showSelectedOnly by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val filteredChats = remember(chats, searchQuery, showSelectedOnly) {
        chats.filter { chat ->
            val matchesQuery = searchQuery.isBlank() || chat.title.contains(searchQuery, ignoreCase = true)
            val matchesSelected = !showSelectedOnly || chat.isPinnedLocally
            matchesQuery && matchesSelected
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = when {
            maxWidth >= 1000.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Telegram Channels & Chats",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (selectedCount > 0) {
                            "$selectedCount selected for Home • Tap checkmarks to customize"
                        } else {
                            "Select channels with the checkmark to show their media on Home"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedCount > 0) {
                    TvFocusPillButton(
                        text = "Clear ($selectedCount)",
                        onClick = onClearSelected
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = Color.White
                    )
                } else {
                    TvFocusIconButton(
                        onClick = onRefresh,
                        icon = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh),
                        modifier = Modifier.testTag("channels_refresh_button")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter channels or chats...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        TvFocusIconButton(
                            onClick = { searchQuery = "" },
                            icon = Icons.Filled.Close,
                            contentDescription = "Clear search"
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.moveFocus(FocusDirection.Down) }),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.20f),
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channels_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                modifier = Modifier
                    .focusRestorer()
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    TvFocusPillButton(
                        text = "Selected ($selectedCount)",
                        isSelected = showSelectedOnly,
                        onClick = { showSelectedOnly = !showSelectedOnly }
                    )
                }
                val categories: List<Pair<ChatCategory?, String>> = listOf(
                    null to "All",
                    ChatCategory.CHANNEL to "Channels",
                    ChatCategory.GROUP to "Groups",
                    ChatCategory.SAVED to "Saved Messages",
                    ChatCategory.PRIVATE to "Direct"
                )
                items(categories) { (category, label) ->
                    TvFocusPillButton(
                        text = label,
                        isSelected = !showSelectedOnly && selectedCategory == category,
                        onClick = {
                            showSelectedOnly = false
                            onSelectCategory(category)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (filteredChats.isEmpty() && !isLoading) {
                EmptyMediaVaultCard(
                    title = "No Matching Chats",
                    subtitle = "Refresh or adjust your category filter to discover Telegram channels.",
                    onAction = onRefresh,
                    actionLabel = "Refresh Channels"
                )
            } else {
                TvFocusPivotLayout(parentFraction = 0.16f) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val rows = filteredChats.chunked(columns)
                        items(rows) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                rowItems.forEach { chat ->
                                    ChatChannelCard(
                                        chat = chat,
                                        onClick = { onOpenChat(chat) },
                                        onTogglePin = { onTogglePin(chat) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columns - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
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
fun ChannelMediaScreen(
    chatTitle: String,
    mediaItems: List<TelegramMediaItem>,
    selectedFilter: MediaFilter,
    searchQuery: String,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    canLoadMore: Boolean,
    onBack: () -> Unit,
    onFilterChange: (MediaFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayMedia: (TelegramMediaItem, List<TelegramMediaItem>, Boolean) -> Unit,
    onOpenDetails: (CatalogEntry) -> Unit,
    onToggleDownload: (TelegramMediaItem) -> Unit,
    onDeleteCache: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val focusManager = LocalFocusManager.current
    var inspectedMedia by remember { mutableStateOf<TelegramMediaItem?>(null) }
    var activeSeriesKey by remember { mutableStateOf<String?>(null) }
    val groupedEntries = remember(mediaItems) { SeriesGrouper.group(mediaItems) }
    val liveActiveSeries = remember(activeSeriesKey, groupedEntries) {
        activeSeriesKey?.let { key ->
            groupedEntries.firstOrNull { it.key == key } as? CatalogEntry.Series
        }
    }
    val liveInspectedMedia = remember(inspectedMedia, mediaItems) {
        inspectedMedia?.let { current ->
            mediaItems.firstOrNull { it.stableKey == current.stableKey } ?: current
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = when {
            maxWidth >= 1000.dp -> 5
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvFocusIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.testTag("channel_back_button")
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chatTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${mediaItems.size} playable media files",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = Color.White
                    )
                } else {
                    TvFocusIconButton(
                        onClick = onRefresh,
                        icon = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search episodes, movies, or audio...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        TvFocusIconButton(
                            onClick = { onSearchChange("") },
                            icon = Icons.Filled.Close,
                            contentDescription = "Clear search"
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.moveFocus(FocusDirection.Down) }),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.20f),
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("channel_media_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                modifier = Modifier
                    .focusRestorer()
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val filters = listOf(
                    MediaFilter.ALL to "All Media",
                    MediaFilter.VIDEO to "Videos",
                    MediaFilter.AUDIO to "Audio"
                )
                items(filters) { (filter, label) ->
                    TvFocusPillButton(
                        text = label,
                        isSelected = selectedFilter == filter,
                        onClick = { onFilterChange(filter) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (mediaItems.isEmpty() && !isLoading) {
                EmptyMediaVaultCard(
                    title = "No Playable Media Here",
                    subtitle = "This chat has no matching videos, MKV/MP4 documents, or audio files.",
                    onAction = onRefresh,
                    actionLabel = "Refresh Channel"
                )
            } else {
                TvFocusPivotLayout(parentFraction = 0.16f) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val rows = groupedEntries.chunked(columns)
                        items(rows) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                rowItems.forEach { entry ->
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
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columns - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        if (canLoadMore) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isLoadingMore) {
                                        CircularProgressIndicator(color = Color.White)
                                    } else {
                                        TvFocusPillButton(
                                            text = "Load Older Media",
                                            icon = Icons.Filled.ExpandMore,
                                            onClick = onLoadMore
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
            onPlay = { onPlayMedia(liveInspectedMedia, mediaItems, false) },
            onStartOver = { onPlayMedia(liveInspectedMedia, mediaItems, true) },
            onToggleDownload = { onToggleDownload(liveInspectedMedia) },
            onDeleteCache = { onDeleteCache(liveInspectedMedia.fileId) },
            onDismiss = { inspectedMedia = null }
        )
    }
}
