package com.example.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.ChatCategory
import com.example.data.model.MediaKind
import com.example.data.model.TelegramChatItem
import com.example.data.model.TelegramMediaItem
import com.example.ui.theme.LocalTeleStreamColors
import com.example.util.FormatUtils
import java.io.File

@Composable
fun isTelevisionDevice(): Boolean {
    val configuration = LocalConfiguration.current
    return (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION
}

/**
 * Apple TV frosted liquid-glass pill button with crisp white D-pad focus highlight & spring scale.
 */
@Composable
fun TvFocusPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    isSelected: Boolean = false,
    enabled: Boolean = true
) {
    val extColors = LocalTeleStreamColors.current
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "pillScale"
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.08f)
            isFocused -> Color.White
            isPrimary -> Color.White.copy(alpha = 0.92f)
            isSelected -> Color.White.copy(alpha = 0.24f)
            else -> extColors.frostedPill
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "pillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.35f)
            isFocused || isPrimary -> Color(0xFF090C12)
            else -> Color.White
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "pillFg"
    )
    val borderStroke = when {
        isFocused -> BorderStroke(2.dp, Color.White)
        isSelected -> BorderStroke(1.5.dp, Color.White.copy(alpha = 0.65f))
        !isPrimary -> BorderStroke(1.dp, extColors.frostedBorder)
        else -> null
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        border = borderStroke,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused }
            .height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Apple TV circular/squircle frosted icon button with unmistakable white D-pad focus halo.
 */
@Composable
fun TvFocusIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    isPrimary: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    sizeDp: Int = 48
) {
    val extColors = LocalTeleStreamColors.current
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "iconScale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.06f)
            isFocused -> Color.White
            isPrimary -> Color.White.copy(alpha = 0.94f)
            isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            else -> extColors.frostedPill
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "iconBg"
    )
    val fgColor = when {
        !enabled -> Color.White.copy(alpha = 0.30f)
        isFocused || isPrimary -> Color(0xFF090C12)
        tint != null -> tint
        isActive -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = bgColor,
        contentColor = fgColor,
        border = when {
            isFocused -> BorderStroke(2.dp, Color.White)
            isActive -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
            !isPrimary -> BorderStroke(1.dp, extColors.frostedBorder)
            else -> null
        },
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(sizeDp.coerceAtLeast(48).dp)
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaPosterCard(
    item: TelegramMediaItem,
    onPlayClick: () -> Unit,
    onDetailsClick: (() -> Unit)? = null,
    onDownloadClick: (() -> Unit)? = null,
    usePortraitPoster: Boolean = item.mediaKind == MediaKind.VIDEO,
    seriesBadgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val extColors = LocalTeleStreamColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "mediaCardScale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "mediaCardBorder"
    )

    val cardAspectRatio = if (usePortraitPoster) 2f / 3f else 16f / 9f
    val imageModel: Any? = when {
        !item.posterUrl.isNullOrBlank() -> item.posterUrl
        !item.thumbnailPath.isNullOrBlank() -> File(item.thumbnailPath)
        else -> null
    }

    val context = LocalContext.current
    val imageRequest = remember(imageModel) {
        if (imageModel == null) null
        else {
            ImageRequest.Builder(context)
                .data(imageModel)
                .size(300, 450)
                .crossfade(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }

    Column(modifier = modifier) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onPlayClick,
                    onLongClick = { onDetailsClick?.invoke() }
                )
                .testTag("media_card_${item.stableKey}"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = if (isFocused) Color(0xFF263044) else MaterialTheme.colorScheme.surfaceContainer
            ),
            border = BorderStroke(if (isFocused) 3.dp else 1.dp, borderColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(cardAspectRatio)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.matchedTitle ?: item.title,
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
                                    colors = listOf(
                                        Color(0xFF1A2233),
                                        Color(0xFF101521),
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = if (item.mediaKind == MediaKind.VIDEO) {
                                    Icons.Filled.Movie
                                } else {
                                    Icons.Filled.AudioFile
                                },
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = item.matchedTitle ?: item.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Bottom cinema vignette
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))
                            )
                        )
                )

                // Top-left resolution / year / cached pills
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val badgeText = item.resolutionLabel
                        ?: if (item.mediaKind == MediaKind.AUDIO) "AUDIO" else "HD"
                    Surface(
                        color = if (item.resolutionLabel == "4K") extColors.badgeAmber else Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.22f))
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.resolutionLabel == "4K") Color.Black else Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (!seriesBadgeText.isNullOrBlank()) {
                        Surface(
                            color = extColors.cinemaAccent.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = seriesBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (!item.episodeTag.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = item.episodeTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF090C12),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (item.matchedYear != null) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f))
                        ) {
                            Text(
                                text = item.matchedYear.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (item.partFileIds.size > 1) {
                        Surface(
                            color = extColors.badgeAmber.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${item.partFileIds.size} PARTS",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF090C12),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (item.isDownloaded) {
                        Surface(
                            color = extColors.streamGreen.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Offline Ready",
                                tint = Color.Black,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(12.dp)
                            )
                        }
                    }
                }

                // Centered translucent Apple TV Play glyph when focused
                if (isFocused) {
                    Surface(
                        modifier = Modifier.align(Alignment.Center),
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.94f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_media),
                            tint = Color(0xFF090C12),
                            modifier = Modifier
                                .padding(10.dp)
                                .size(24.dp)
                        )
                    }
                }

                // Bottom-right duration pill
                if (item.durationMs > 0L) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                        color = Color.Black.copy(alpha = 0.76f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = FormatUtils.formatDuration(item.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Progress bar along bottom edge
                val progressFraction = when {
                    item.isDownloading -> item.downloadProgress
                    item.resumePositionMs > 0L && item.durationMs > 0L ->
                        (item.resumePositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (progressFraction > 0f) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .align(Alignment.BottomCenter),
                        color = if (item.isDownloading) extColors.streamGreen else Color.White,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = item.matchedTitle ?: item.title,
            style = MaterialTheme.typography.titleSmall,
            color = if (isFocused) Color.White else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = listOfNotNull(
                    item.matchedYear?.toString(),
                    item.chatTitle.takeIf { it.isNotBlank() },
                    FormatUtils.formatBytes(item.fileSizeBytes)
                ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (onDownloadClick != null) {
                TvFocusIconButton(
                    onClick = onDownloadClick,
                    icon = if (item.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                    contentDescription = "Download media",
                    isActive = item.isDownloading,
                    tint = when {
                        item.isDownloaded -> extColors.streamGreen
                        item.isDownloading -> MaterialTheme.colorScheme.primary
                        else -> Color.White.copy(alpha = 0.78f)
                    },
                    sizeDp = 48
                )
            }

            if (onDetailsClick != null) {
                TvFocusIconButton(
                    onClick = onDetailsClick,
                    icon = Icons.Filled.Info,
                    contentDescription = stringResource(R.string.cd_media_details),
                    tint = Color.White.copy(alpha = 0.78f),
                    sizeDp = 48
                )
            }
        }
    }
}

@Composable
fun ChatChannelCard(
    chat: TelegramChatItem,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalTeleStreamColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.035f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "chatCardScale"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            chat.isPinnedLocally -> extColors.streamGreen.copy(alpha = 0.55f)
            else -> Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "chatCardBorder"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Card(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .testTag("chat_card_${chat.chatId}"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = if (isFocused) Color(0xFF232B3D) else MaterialTheme.colorScheme.surfaceContainer
            ),
            border = BorderStroke(if (isFocused) 2.5.dp else 1.dp, borderColor)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.secondaryContainer
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!chat.photoLocalPath.isNullOrBlank()) {
                        AsyncImage(
                            model = File(chat.photoLocalPath),
                            contentDescription = chat.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = chat.title.take(2).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chat.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isFocused) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val (catLabel, catIcon) = when (chat.category) {
                            ChatCategory.CHANNEL -> "Channel" to Icons.Filled.Movie
                            ChatCategory.GROUP -> "Group" to Icons.Filled.Forum
                            ChatCategory.SAVED -> "Saved" to Icons.Filled.Folder
                            ChatCategory.PRIVATE -> "Direct" to Icons.Filled.Person
                        }
                        Icon(
                            imageVector = catIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = catLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (chat.isPinnedLocally) {
                            Surface(
                                color = extColors.streamGreen.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "SELECTED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extColors.streamGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        TvFocusIconButton(
            onClick = onTogglePin,
            icon = if (chat.isPinnedLocally) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
            contentDescription = stringResource(R.string.cd_pin_channel),
            isActive = chat.isPinnedLocally,
            tint = if (chat.isPinnedLocally) extColors.streamGreen else Color.White.copy(alpha = 0.65f),
            modifier = Modifier.testTag("pin_chat_${chat.chatId}")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppleTvHeroShowcase(
    featuredItems: List<TelegramMediaItem>,
    selectedIndex: Int,
    selectedChannelCount: Int = 0,
    isLoading: Boolean = false,
    onSelectIndex: (Int) -> Unit,
    onPlayClick: (TelegramMediaItem) -> Unit,
    onDetailsClick: (TelegramMediaItem) -> Unit,
    onDownloadClick: (TelegramMediaItem) -> Unit,
    onBrowseChannels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalTeleStreamColors.current
    val leadItem = featuredItems.getOrNull(selectedIndex.coerceIn(0, (featuredItems.size - 1).coerceAtLeast(0)))
    val isTv = isTelevisionDevice()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isTv) 320.dp else 250.dp)
            .testTag("hero_banner_card"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val heroBgModel: Any? = when {
                !leadItem?.thumbnailPath.isNullOrBlank() -> File(leadItem.thumbnailPath!!)
                !leadItem?.posterUrl.isNullOrBlank() -> leadItem.posterUrl
                else -> null
            }
            val context = LocalContext.current
            val heroImageRequest = remember(heroBgModel) {
                if (heroBgModel == null) null
                else {
                    ImageRequest.Builder(context)
                        .data(heroBgModel)
                        .size(960, 540)
                        .crossfade(120)
                        .build()
                }
            }

            AnimatedContent(
                targetState = leadItem?.stableKey ?: "empty",
                transitionSpec = { androidx.compose.animation.fadeIn(animationSpec = tween(120)) togetherWith androidx.compose.animation.fadeOut(animationSpec = tween(120)) },
                label = "heroBackdrop"
            ) { _ ->
                if (heroImageRequest != null) {
                    AsyncImage(
                        model = heroImageRequest,
                        contentDescription = leadItem?.matchedTitle ?: leadItem?.title,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_cinema_hero),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Apple TV rich directional dark vignette so white text & frosted pills pop effortlessly
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF006080E),
                                Color(0xB8080C14),
                                Color(0x33080C14)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x22000000),
                                Color(0x00000000),
                                Color(0xE605070B)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isTv) 32.dp else 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.28f))
                        ) {
                            Text(
                                text = "UP NEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        if (leadItem?.resolutionLabel != null) {
                            Surface(
                                color = if (leadItem.resolutionLabel == "4K") extColors.badgeAmber else Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = leadItem.resolutionLabel!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (leadItem.resolutionLabel == "4K") Color.Black else Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (!leadItem?.episodeTag.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = leadItem?.episodeTag!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF090C12),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (leadItem?.matchedYear != null) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = leadItem.matchedYear.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (featuredItems.size > 1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvFocusIconButton(
                                onClick = {
                                    val prev = (selectedIndex - 1 + featuredItems.size) % featuredItems.size
                                    onSelectIndex(prev)
                                },
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous spotlight"
                            )
                            Text(
                                text = "${selectedIndex + 1}/${featuredItems.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                softWrap = false
                            )
                            TvFocusIconButton(
                                onClick = {
                                    val next = (selectedIndex + 1) % featuredItems.size
                                    onSelectIndex(next)
                                },
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next spotlight"
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f).widthIn(max = 680.dp)) {
                        val emptyHeadline = when {
                            isLoading -> "Loading Selected Channels..."
                            selectedChannelCount == 0 -> "Select Your Telegram Channels"
                            else -> "No Media in Selected Channels"
                        }
                        val emptyBody = when {
                            isLoading -> "Fetching videos, MKV releases, and posters from your selected Telegram channels."
                            selectedChannelCount == 0 -> "Only movies and shows from channels you select will appear on Home."
                            else -> "Select additional Telegram channels or open Channels to browse all chats."
                        }
                        Text(
                            text = leadItem?.let { it.matchedTitle ?: it.title } ?: emptyHeadline,
                            style = if (isTv) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = leadItem?.let {
                                listOfNotNull(
                                    it.chatTitle.takeIf { c -> c.isNotBlank() },
                                    it.durationMs.takeIf { d -> d > 0L }?.let { d -> FormatUtils.formatDuration(d) },
                                    FormatUtils.formatBytes(it.fileSizeBytes)
                                ).joinToString("  •  ")
                            } ?: emptyBody,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!leadItem?.posterUrl.isNullOrBlank()) {
                        Card(
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .width(if (isTv) 108.dp else 72.dp)
                                .aspectRatio(2f / 3f)
                                .shadow(16.dp, MaterialTheme.shapes.small)
                        ) {
                            AsyncImage(
                                model = leadItem!!.posterUrl,
                                contentDescription = leadItem.matchedTitle ?: leadItem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (leadItem != null) {
                        TvFocusPillButton(
                            text = if (leadItem.resumePositionMs > 2_000L) "Resume" else "Play",
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            onClick = { onPlayClick(leadItem) }
                        )
                        TvFocusPillButton(
                            text = "Details",
                            icon = Icons.Filled.Info,
                            onClick = { onDetailsClick(leadItem) }
                        )
                        TvFocusPillButton(
                            text = when {
                                leadItem.isDownloaded -> "Offline Ready"
                                leadItem.isDownloading -> "Caching ${(leadItem.downloadProgress * 100).toInt()}%"
                                else -> "Download"
                            },
                            icon = if (leadItem.isDownloaded) Icons.Filled.CheckCircle else Icons.Filled.Download,
                            isSelected = leadItem.isDownloaded || leadItem.isDownloading,
                            onClick = { onDownloadClick(leadItem) }
                        )
                    } else {
                        TvFocusPillButton(
                            text = if (selectedChannelCount == 0) "Select Channels" else "Manage Channels",
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            onClick = onBrowseChannels
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailsDialog(
    item: TelegramMediaItem,
    onPlay: () -> Unit,
    onStartOver: (() -> Unit)? = null,
    onToggleDownload: () -> Unit,
    onDeleteCache: (() -> Unit)? = null,
    onRemoveHistory: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val extColors = LocalTeleStreamColors.current
    val headerBgModel: Any? = when {
        !item.thumbnailPath.isNullOrBlank() -> File(item.thumbnailPath)
        !item.posterUrl.isNullOrBlank() -> item.posterUrl
        else -> null
    }
    val posterModel: Any? = when {
        !item.posterUrl.isNullOrBlank() -> item.posterUrl
        !item.thumbnailPath.isNullOrBlank() -> File(item.thumbnailPath)
        else -> null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 640.dp),
            shape = MaterialTheme.shapes.large,
            color = Color(0xFF121722),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    if (headerBgModel != null) {
                        AsyncImage(
                            model = headerBgModel,
                            contentDescription = item.matchedTitle ?: item.title,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_cinema_hero),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x5506080E), Color(0xF5121722))
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (posterModel != null) {
                            Card(
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .width(88.dp)
                                    .aspectRatio(2f / 3f)
                            ) {
                                AsyncImage(
                                    model = posterModel,
                                    contentDescription = item.matchedTitle ?: item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.matchedTitle ?: item.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    item.matchedYear?.toString(),
                                    item.episodeTag,
                                    item.chatTitle.takeIf { it.isNotBlank() },
                                    item.resolutionLabel,
                                    item.durationMs.takeIf { it > 0L }?.let { FormatUtils.formatDuration(it) },
                                    FormatUtils.formatBytes(item.fileSizeBytes),
                                    item.mimeType
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (item.caption.isNotBlank()) {
                        Text(
                            text = item.caption,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (item.isDownloading) {
                        LinearProgressIndicator(
                            progress = { item.downloadProgress },
                            modifier = Modifier.fillMaxWidth().height(5.dp),
                            color = extColors.streamGreen
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvFocusPillButton(
                            text = if (item.resumePositionMs > 2_000L) {
                                "Resume (${FormatUtils.formatDuration(item.resumePositionMs)})"
                            } else {
                                "Play Now"
                            },
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            onClick = {
                                onDismiss()
                                onPlay()
                            }
                        )

                        if (onStartOver != null && item.resumePositionMs > 2_000L) {
                            TvFocusPillButton(
                                text = "Start Over",
                                icon = Icons.Filled.Replay,
                                onClick = {
                                    onDismiss()
                                    onStartOver()
                                }
                            )
                        }

                        if (item.isDownloaded && onDeleteCache != null) {
                            TvFocusPillButton(
                                text = "Delete Cache",
                                icon = Icons.Filled.DeleteOutline,
                                onClick = onDeleteCache
                            )
                        } else {
                            TvFocusPillButton(
                                text = if (item.isDownloading) "Cancel Download" else "Download Offline",
                                icon = Icons.Filled.Download,
                                onClick = onToggleDownload
                            )
                        }

                        if (onRemoveHistory != null) {
                            TvFocusPillButton(
                                text = "Remove History",
                                icon = Icons.Filled.DeleteOutline,
                                onClick = {
                                    onRemoveHistory()
                                    onDismiss()
                                }
                            )
                        }

                        TvFocusPillButton(
                            text = "Close",
                            onClick = onDismiss
                        )
                    }
                }
            }
        }
    }
}
