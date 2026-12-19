package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalTeleStreamColors
import com.example.ui.theme.SpaceGroteskFontFamily

data class TvRailDestination(
    val id: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val selected: Boolean,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * Slim obsidian icon-only vertical navigation rail for Android TV and wide cinema layouts.
 * Mirrors the minimalist edge-to-edge theater aesthetic with D-pad focus rings, active accent bar,
 * and automatic focus restoration to the currently active route.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvNavigationRail(
    destinations: List<TvRailDestination>,
    isRefreshing: Boolean,
    onSearchClick: () -> Unit,
    onRefreshClick: () -> Unit,
    showRightFade: Boolean = true,
    modifier: Modifier = Modifier
) {
    val extColors = LocalTeleStreamColors.current
    val selectedFocusRequester = remember { FocusRequester() }

    Box(
        modifier = modifier
            .width(68.dp)
            .fillMaxHeight()
            .background(
                if (showRightFade) {
                    Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 0.98f),
                        0.78f to Color.Black.copy(alpha = 0.92f),
                        1.0f to Color.Black.copy(alpha = 0.72f)
                    )
                } else {
                    Brush.horizontalGradient(listOf(Color.Black, Color.Black))
                }
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Subtle brand monogram at top of rail
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "T",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = extColors.cinemaAccent,
                modifier = Modifier.semantics { contentDescription = "TeleStream" }
            )
        }

        // Centered focus-grouped icon stack so Left/Right restores cleanly to the active route
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .focusRestorer { selectedFocusRequester }
                .focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvRailIconItem(
                icon = Icons.Outlined.Search,
                contentDescription = stringResource(R.string.cd_search),
                selected = false,
                accentColor = extColors.cinemaAccent,
                testTag = "nav_search",
                onClick = onSearchClick
            )

            destinations.forEach { dest ->
                TvRailIconItem(
                    icon = if (dest.selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                    selected = dest.selected,
                    accentColor = extColors.cinemaAccent,
                    testTag = dest.testTag,
                    onClick = dest.onClick,
                    modifier = if (dest.selected) Modifier.focusRequester(selectedFocusRequester) else Modifier
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (isRefreshing) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                }
            } else {
                TvRailIconItem(
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh),
                    selected = false,
                    accentColor = extColors.cinemaAccent,
                    testTag = "home_refresh_button",
                    onClick = onRefreshClick
                )
            }
        }
    }
}

@Composable
private fun TvRailIconItem(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1.0f,
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs, easing = FastOutSlowInEasing),
        label = "tvRailScale"
    )
    val iconColor by animateColorAsState(
        targetValue = when {
            isFocused || selected -> Color.White
            else -> Color.White.copy(alpha = 0.60f)
        },
        animationSpec = tween(durationMillis = TvMotion.FocusDurationMs),
        label = "tvRailIconColor"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (isFocused) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color.White.copy(alpha = 0.16f),
                border = BorderStroke(1.5.dp, Color.White)
            ) {}
        }

        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )

            if (selected) {
                // Small cinema red status dot on top-right corner of active icon
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }

        if (selected) {
            // Crisp crimson active underline bar below the active icon
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .width(18.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accentColor)
            )
        }
    }
}
