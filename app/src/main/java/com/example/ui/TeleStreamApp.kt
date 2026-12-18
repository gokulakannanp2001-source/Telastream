package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.data.model.TelegramAuthState
import com.example.ui.components.TvFocusIconButton
import com.example.ui.components.isTelevisionDevice
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChannelMediaScreen
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalTeleStreamColors
import com.example.viewmodel.TeleStreamViewModel
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object ChannelsRoute
@Serializable data class ChannelDetailRoute(val chatId: Long, val chatTitle: String)
@Serializable object DownloadsRoute
@Serializable object SettingsRoute
@Serializable object PlayerRoute

private data class TopDestination(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun TeleStreamApp(
    viewModel: TeleStreamViewModel = viewModel()
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()

    if (authState !is TelegramAuthState.Ready) {
        AuthScreen(
            authState = authState,
            isBusy = authBusy,
            errorMessage = authError,
            onRequestQr = viewModel::requestQrLogin,
            onSubmitPhone = viewModel::submitPhoneNumber,
            onSubmitCode = viewModel::submitAuthCode,
            onSubmitPassword = viewModel::submitPassword,
            onClearError = viewModel::clearAuthError,
            onResetAuth = {
                viewModel.clearAuthError()
                viewModel.clientManager.initialize(forceRestart = true)
            },
            onRetryInit = {
                viewModel.clearAuthError()
                viewModel.clientManager.initialize(forceRestart = true)
            },
            onSaveCredentials = viewModel::saveTelegramCredentials,
            currentApiId = viewModel.clientManager.apiId,
            currentApiHash = viewModel.clientManager.apiHash
        )
        return
    }

    val readyState = authState as TelegramAuthState.Ready
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isPlayerRoute = currentDestination?.hasRoute<PlayerRoute>() == true

    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val selectedSourceChats by viewModel.selectedSourceChats.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val featuredMedia by viewModel.featuredMedia.collectAsStateWithLifecycle()
    val chatMedia by viewModel.chatMedia.collectAsStateWithLifecycle()
    val mediaFilter by viewModel.mediaFilter.collectAsStateWithLifecycle()
    val mediaSearchQuery by viewModel.mediaSearchQuery.collectAsStateWithLifecycle()
    val isLoadingChats by viewModel.isLoadingChats.collectAsStateWithLifecycle()
    val isLoadingHome by viewModel.isLoadingHome.collectAsStateWithLifecycle()
    val isLoadingMedia by viewModel.isLoadingMedia.collectAsStateWithLifecycle()
    val isLoadingMoreMedia by viewModel.isLoadingMoreMedia.collectAsStateWithLifecycle()
    val canLoadMoreMedia by viewModel.canLoadMoreMedia.collectAsStateWithLifecycle()
    val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
    val fileCache by viewModel.fileCache.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val activePlaylist by viewModel.activePlaylist.collectAsStateWithLifecycle()
    val activeMediaIndex by viewModel.activeMediaIndex.collectAsStateWithLifecycle()
    val storageBytes by viewModel.storageBytes.collectAsStateWithLifecycle()

    val destinations = listOf(
        TopDestination(HomeRoute, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
        TopDestination(ChannelsRoute, R.string.nav_channels, Icons.Filled.Forum, Icons.Outlined.Forum, "nav_channels"),
        TopDestination(DownloadsRoute, R.string.nav_downloads, Icons.Filled.Download, Icons.Outlined.Download, "nav_downloads"),
        TopDestination(SettingsRoute, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isTv = isTelevisionDevice()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0E1420),
                        Color(0xFF070A10),
                        Color(0xFF000000)
                    )
                )
            )
    ) {
        val useAppleTvTopBar = isTv || preferences.useTvLayout || maxWidth >= 640.dp
        val horizontalPad = if (isTv) 48.dp else 14.dp
        val verticalPad = if (isTv) 20.dp else 10.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useAppleTvTopBar && !isPlayerRoute) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useAppleTvTopBar && !isPlayerRoute) {
                    AppleTvTopBar(
                        userName = readyState.userName,
                        destinations = destinations,
                        currentDestination = currentDestination,
                        isRefreshing = isLoadingChats,
                        onNavigate = ::navigateTopLevel,
                        onRefresh = viewModel::refreshLibrary,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = if (isTv) 24.dp else 12.dp,
                                bottom = 8.dp
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .let { mod ->
                            if (isPlayerRoute) mod
                            else mod
                                .then(if (!useAppleTvTopBar) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier.windowInsetsPadding(WindowInsets.navigationBars))
                                .padding(horizontal = horizontalPad, vertical = verticalPad)
                        },
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        modifier = if (isPlayerRoute) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .fillMaxSize()
                                .widthIn(max = 1360.dp)
                        }
                    ) {
                        composable<HomeRoute> {
                            HomeScreen(
                                userName = readyState.userName,
                                featuredMedia = featuredMedia,
                                watchHistory = watchHistory,
                                selectedChats = selectedSourceChats,
                                availableChats = allChats,
                                isLoading = isLoadingHome,
                                useTvLayout = useAppleTvTopBar,
                                onRefresh = viewModel::refreshLibrary,
                                onPlayMedia = { item, queue, startOver ->
                                    viewModel.preparePlayback(item, queue, startOver)
                                    navController.navigate(PlayerRoute)
                                },
                                onResumeHistory = { entry, startOver ->
                                    viewModel.playFromHistory(entry, startOver)
                                    navController.navigate(PlayerRoute)
                                },
                                historyToMediaItem = viewModel::historyEntryToMediaItem,
                                onRemoveHistory = viewModel::removeHistoryItem,
                                onOpenChat = { chat ->
                                    viewModel.openChat(chat)
                                    navController.navigate(ChannelDetailRoute(chat.chatId, chat.title))
                                },
                                onTogglePinChat = viewModel::togglePinChat,
                                onBrowseChannels = { navigateTopLevel(ChannelsRoute) },
                                onToggleDownload = viewModel::toggleDownload,
                                onDeleteCache = viewModel::deleteCachedFile
                            )
                        }

                        composable<ChannelsRoute> {
                            ChannelsScreen(
                                chats = chats,
                                selectedCategory = selectedCategory,
                                selectedCount = selectedSourceChats.size,
                                isLoading = isLoadingChats,
                                onSelectCategory = viewModel::selectCategory,
                                onRefresh = viewModel::refreshLibrary,
                                onClearSelected = viewModel::clearSelectedChannels,
                                onOpenChat = { chat ->
                                    viewModel.openChat(chat)
                                    navController.navigate(ChannelDetailRoute(chat.chatId, chat.title))
                                },
                                onTogglePin = viewModel::togglePinChat
                            )
                        }

                        composable<ChannelDetailRoute> { entry ->
                            val route = entry.toRoute<ChannelDetailRoute>()
                            ChannelMediaScreen(
                                chatTitle = route.chatTitle,
                                mediaItems = chatMedia,
                                selectedFilter = mediaFilter,
                                searchQuery = mediaSearchQuery,
                                isLoading = isLoadingMedia,
                                isLoadingMore = isLoadingMoreMedia,
                                canLoadMore = canLoadMoreMedia,
                                onBack = { navController.popBackStack() },
                                onFilterChange = viewModel::setMediaFilter,
                                onSearchChange = viewModel::setMediaSearchQuery,
                                onRefresh = viewModel::loadSelectedChatMedia,
                                onLoadMore = viewModel::loadMoreChatMedia,
                                onPlayMedia = { item, queue, startOver ->
                                    viewModel.preparePlayback(item, queue, startOver)
                                    navController.navigate(PlayerRoute)
                                },
                                onToggleDownload = viewModel::toggleDownload,
                                onDeleteCache = viewModel::deleteCachedFile
                            )
                        }

                        composable<DownloadsRoute> {
                            val combinedMedia = (featuredMedia + chatMedia)
                            DownloadsScreen(
                                mediaItems = combinedMedia,
                                onPlayMedia = { item ->
                                    viewModel.preparePlayback(item, listOf(item))
                                    navController.navigate(PlayerRoute)
                                },
                                onToggleDownload = viewModel::toggleDownload,
                                onDeleteCache = viewModel::deleteCachedFile
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                authState = readyState,
                                preferences = preferences,
                                storageBytes = storageBytes,
                                onSeekIncrementChange = viewModel::updateSeekIncrement,
                                onDefaultSpeedChange = viewModel::updateDefaultSpeed,
                                onAutoPlayNextChange = viewModel::updateAutoPlayNext,
                                onShowDebugHudChange = viewModel::updateShowDebugHud,
                                onUseTvLayoutChange = viewModel::updateUseTvLayout,
                                onCacheLimitChange = viewModel::updateCacheLimitMb,
                                onCleanCache = viewModel::cleanCacheNow,
                                onClearHistory = viewModel::clearHistory,
                                onLogOut = viewModel::logOut
                            )
                        }

                        composable<PlayerRoute> {
                            PlayerScreen(
                                playlist = activePlaylist,
                                currentIndex = activeMediaIndex,
                                clientManager = viewModel.clientManager,
                                fileCache = fileCache,
                                preferences = preferences,
                                onSelectIndex = viewModel::skipToIndex,
                                onSaveProgress = viewModel::saveWatchProgress,
                                onBack = {
                                    viewModel.enforceCacheLimitOnPlayerExit()
                                    navController.popBackStack()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleTvTopBar(
    userName: String,
    destinations: List<TopDestination>,
    currentDestination: androidx.navigation.NavDestination?,
    isRefreshing: Boolean,
    onNavigate: (Any) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalTeleStreamColors.current

    @Composable
    fun BrandWordmark() {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "TeleStream",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Surface(
                color = Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "TV",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }

    @Composable
    fun StatusAndRefresh() {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = userName,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp)
            )
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            } else {
                TvFocusIconButton(
                    onClick = onRefresh,
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh),
                    modifier = Modifier.testTag("home_refresh_button")
                )
            }
        }
    }

    @Composable
    fun FloatingTabPill(compact: Boolean) {
        Surface(
            color = extColors.frostedPill,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, extColors.frostedBorder)
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                destinations.forEach { dest ->
                    val selected = currentDestination?.hasRoute(dest.route::class) == true
                    var isFocused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(
                        targetValue = if (isFocused) 1.05f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
                        label = "topTabScale"
                    )
                    val bgColor by animateColorAsState(
                        targetValue = when {
                            isFocused -> Color.White
                            selected -> Color.White.copy(alpha = 0.22f)
                            else -> Color.Transparent
                        },
                        label = "topTabBg"
                    )
                    val fgColor = when {
                        isFocused -> Color(0xFF090C12)
                        selected -> Color.White
                        else -> Color.White.copy(alpha = 0.78f)
                    }

                    Surface(
                        onClick = { onNavigate(dest.route) },
                        shape = RoundedCornerShape(50),
                        color = bgColor,
                        contentColor = fgColor,
                        modifier = Modifier
                            .scale(scale)
                            .onFocusChanged { isFocused = it.isFocused }
                            .height(if (compact) 48.dp else 44.dp)
                            .testTag(dest.testTag)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (compact) 12.dp else 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                contentDescription = stringResource(dest.labelRes),
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = stringResource(dest.labelRes),
                                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= 740.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BrandWordmark()
                FloatingTabPill(compact = false)
                StatusAndRefresh()
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BrandWordmark()
                    StatusAndRefresh()
                }
                FloatingTabPill(compact = true)
            }
        }
    }
}
