package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.TelegramAuthState
import com.example.data.model.TelegramMediaItem
import com.example.ui.components.TvFocusIconButton
import com.example.ui.components.TvFocusPillButton
import com.example.ui.components.TvFocusPivotLayout
import com.example.ui.components.TvMotion
import com.example.ui.theme.LocalTeleStreamColors
import com.example.util.FormatUtils
import java.io.File

@Composable
fun DownloadsScreen(
    mediaItems: List<TelegramMediaItem>,
    onPlayMedia: (TelegramMediaItem) -> Unit,
    onToggleDownload: (TelegramMediaItem) -> Unit,
    onDeleteCache: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeOrCached = mediaItems.filter { it.isDownloading || it.isDownloaded || it.downloadedBytes > 0L }
        .distinctBy { it.fileId }
    val extColors = LocalTeleStreamColors.current

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "Offline Library & Stream Cache",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White
        )
        Text(
            text = "Active TDLib streams and downloaded movies ready for instant playback",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (activeOrCached.isEmpty()) {
            EmptyMediaVaultCard(
                title = "No Active Downloads",
                subtitle = "Start streaming any video or choose Download in a movie's details to cache it locally."
            )
        } else {
            TvFocusPivotLayout(parentFraction = 0.16f) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                items(activeOrCached, key = { it.fileId }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val thumbModel: Any? = when {
                                    !item.posterUrl.isNullOrBlank() -> item.posterUrl
                                    !item.thumbnailPath.isNullOrBlank() -> File(item.thumbnailPath)
                                    else -> null
                                }
                                if (thumbModel != null) {
                                    AsyncImage(
                                        model = thumbModel,
                                        contentDescription = item.matchedTitle ?: item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(42.dp)
                                            .aspectRatio(2f / 3f)
                                            .clip(MaterialTheme.shapes.extraSmall)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (item.isDownloaded) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.Download
                                        },
                                        contentDescription = null,
                                        tint = if (item.isDownloaded) {
                                            extColors.streamGreen
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.matchedTitle ?: item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FormatUtils.formatBytes(item.downloadedBytes)} / ${FormatUtils.formatBytes(item.fileSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TvFocusIconButton(
                                    onClick = { onPlayMedia(item) },
                                    icon = Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_media),
                                    isPrimary = true
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                if (item.isDownloading) {
                                    TvFocusIconButton(
                                        onClick = { onToggleDownload(item) },
                                        icon = Icons.Filled.Cancel,
                                        contentDescription = "Cancel download",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    TvFocusIconButton(
                                        onClick = { onDeleteCache(item.fileId) },
                                        icon = Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete cached file",
                                        tint = Color.White.copy(alpha = 0.8f)
                                    )
                                }
                            }
                            if (!item.isDownloaded) {
                                Spacer(modifier = Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { item.downloadProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = Color.White.copy(alpha = 0.16f)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    authState: TelegramAuthState.Ready,
    preferences: PlayerPreferences,
    storageBytes: Long,
    onSeekIncrementChange: (Int) -> Unit,
    onDefaultSpeedChange: (Float) -> Unit,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onShowDebugHudChange: (Boolean) -> Unit,
    onUseTvLayoutChange: (Boolean) -> Unit,
    onCacheLimitChange: (Int) -> Unit,
    onCleanCache: () -> Unit,
    onClearHistory: () -> Unit,
    onLogOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusPivotLayout(parentFraction = 0.16f) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        Text(
            text = "Player & Account Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = authState.userName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = authState.phone ?: "Telegram Session Active",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TvFocusPillButton(
                    text = "Sign Out",
                    icon = Icons.AutoMirrored.Filled.Logout,
                    onClick = onLogOut,
                    modifier = Modifier.testTag("logout_button")
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Playback & TV Interface",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )

                TvFocusableToggleRow(
                    title = "Apple TV Interface Mode",
                    subtitle = "Top frosted floating tab pill and horizontal 16:9 shelves",
                    checked = preferences.useTvLayout,
                    onToggle = { onUseTvLayoutChange(!preferences.useTvLayout) }
                )

                Column {
                    Text(
                        text = "Seek Skip Interval (D-Pad Left/Right & Double-Tap)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 15, 30).forEach { secs ->
                            TvFocusPillButton(
                                text = "${secs}s",
                                isSelected = preferences.seekIncrementSeconds == secs,
                                onClick = { onSeekIncrementChange(secs) }
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = "Default Playback Speed",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                            TvFocusPillButton(
                                text = "${speed}x",
                                isSelected = preferences.defaultPlaybackSpeed == speed,
                                onClick = { onDefaultSpeedChange(speed) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                TvFocusableToggleRow(
                    title = "Auto-play next item in chat",
                    subtitle = "Automatically advance through channel episodes",
                    checked = preferences.autoPlayNext,
                    onToggle = { onAutoPlayNextChange(!preferences.autoPlayNext) }
                )

                TvFocusableToggleRow(
                    title = "Show live stream buffer HUD",
                    subtitle = "Display TDLib chunk download progress inside player",
                    checked = preferences.showDebugHud,
                    onToggle = { onShowDebugHudChange(!preferences.showDebugHud) }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TDLib Stream Cache",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        val limitLabel = when {
                            preferences.cacheLimitMb <= 0 -> "Unlimited"
                            preferences.cacheLimitMb >= 1024 -> "${preferences.cacheLimitMb / 1024} GB"
                            else -> "${preferences.cacheLimitMb} MB"
                        }
                        Text(
                            text = "${FormatUtils.formatBytes(storageBytes)} used • Limit: $limitLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column {
                    Text(
                        text = "TV Cache Size Limit",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val cacheOptions = listOf(
                            300 to "300 MB",
                            500 to "500 MB",
                            1024 to "1 GB",
                            2048 to "2 GB",
                            0 to "Unlimited"
                        )
                        cacheOptions.forEach { (limitMb, label) ->
                            TvFocusPillButton(
                                text = label,
                                isSelected = preferences.cacheLimitMb == limitMb,
                                onClick = { onCacheLimitChange(limitMb) },
                                modifier = Modifier.testTag("cache_limit_$limitMb")
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvFocusPillButton(
                        text = if (preferences.cacheLimitMb > 0) "Trim Cache Now" else "Clear Stream Cache",
                        icon = Icons.Filled.DeleteOutline,
                        onClick = onCleanCache,
                        modifier = Modifier.testTag("clean_cache_button")
                    )
                    TvFocusPillButton(
                        text = "Clear History",
                        icon = Icons.Filled.DeleteOutline,
                        onClick = onClearHistory
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun TvFocusableToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bgColor by animateColorAsState(
        targetValue = if (isFocused) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "toggleRowBg"
    )

    Surface(
        shape = MaterialTheme.shapes.small,
        color = bgColor,
        border = if (isFocused) BorderStroke(1.5.dp, Color.White) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggle
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = null
            )
        }
    }
}
