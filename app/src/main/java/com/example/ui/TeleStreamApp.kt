package com.example.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.ui.components.TvNavigationRail
import com.example.ui.components.TvRailDestination
import com.example.ui.components.isTelevisionDevice
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChannelMediaScreen
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaDetailsScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.viewmodel.TeleStreamViewModel
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object ChannelsRoute
@Serializable data class ChannelDetailRoute(val chatId: Long, val chatTitle: String)
@Serializable data class MediaDetailsRoute(val entryKey: String, val fromChannel: Boolean = false)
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

    val isLoadingChats by viewModel.isLoadingChats.collectAsStateWithLifecycle()
    val isLoadingHome by viewModel.isLoadingHome.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    val destinations = remember {
        listOf(
            TopDestination(HomeRoute, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
            TopDestination(ChannelsRoute, R.string.nav_channels, Icons.Filled.Forum, Icons.Outlined.Forum, "nav_channels"),
            TopDestination(DownloadsRoute, R.string.nav_downloads, Icons.Filled.Download, Icons.Outlined.Download, "nav_downloads"),
            TopDestination(SettingsRoute, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
        )
    }

    val navigateTopLevel: (Any) -> Unit = remember(navController) {
        { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val isTv = isTelevisionDevice()
    val isHomeRoute = currentDestination == null || currentDestination.hasRoute<HomeRoute>()
    val isDetailsRoute = currentDestination?.hasRoute<MediaDetailsRoute>() == true

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val useTvRail = isTv || preferences.useTvLayout || maxWidth >= 640.dp
        val fullBleedContent = isPlayerRoute || isDetailsRoute || (useTvRail && isHomeRoute)
        val horizontalPad = if (isTv) 36.dp else 14.dp
        val verticalPad = if (isTv) 20.dp else 10.dp

        Scaffold(
            containerColor = if (useTvRail) {
                Color.Black
            } else {
                Color.Transparent
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!useTvRail && !isPlayerRoute) {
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
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (useTvRail) {
                            Brush.verticalGradient(listOf(Color.Black, Color.Black))
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF0E1420),
                                    Color(0xFF070A10),
                                    Color(0xFF000000)
                                )
                            )
                        }
                    )
                    .padding(innerPadding)
            ) {
                if (useTvRail && !isPlayerRoute) {
                    val tvRailDestinations = remember(destinations, currentDestination, navigateTopLevel) {
                        destinations.map { dest ->
                            TvRailDestination(
                                id = dest.testTag,
                                labelRes = dest.labelRes,
                                selectedIcon = dest.selectedIcon,
                                unselectedIcon = dest.unselectedIcon,
                                selected = currentDestination?.hasRoute(dest.route::class) == true ||
                                    (currentDestination == null && dest.route == HomeRoute),
                                testTag = dest.testTag,
                                onClick = { navigateTopLevel(dest.route) }
                            )
                        }
                    }
                    TvNavigationRail(
                        destinations = tvRailDestinations,
                        isRefreshing = isLoadingChats || isLoadingHome,
                        onSearchClick = { navigateTopLevel(ChannelsRoute) },
                        onRefreshClick = viewModel::refreshLibrary,
                        showRightFade = isHomeRoute
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .let { mod ->
                            if (fullBleedContent) {
                                mod
                            } else {
                                mod
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .then(
                                        if (useTvRail) Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                        else Modifier
                                    )
                                    .padding(horizontal = horizontalPad, vertical = verticalPad)
                            }
                        },
                    contentAlignment = if (fullBleedContent) Alignment.TopStart else Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None },
                        modifier = if (fullBleedContent) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .fillMaxSize()
                                .widthIn(max = 1360.dp)
                        }
                    ) {
                        composable<HomeRoute> {
                            val featuredMedia by viewModel.featuredMedia.collectAsStateWithLifecycle()
                            val groupedHomeEntries by viewModel.groupedHomeEntries.collectAsStateWithLifecycle()
                            val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
                            val selectedSourceChats by viewModel.selectedSourceChats.collectAsStateWithLifecycle()
                            val allChats by viewModel.allChats.collectAsStateWithLifecycle()
                            HomeScreen(
                                userName = readyState.userName,
                                featuredMedia = featuredMedia,
                                groupedVideoEntriesOverride = groupedHomeEntries,
                                watchHistory = watchHistory,
                                selectedChats = selectedSourceChats,
                                availableChats = allChats,
                                isLoading = isLoadingHome,
                                useTvLayout = useTvRail,
                                onRefresh = viewModel::refreshLibrary,
                                onPlayMedia = { item, queue, startOver ->
                                    viewModel.preparePlayback(item, queue, startOver)
                                    navController.navigate(PlayerRoute)
                                },
                                onOpenDetails = { entry ->
                                    navController.navigate(MediaDetailsRoute(entry.key, fromChannel = false))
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

                        composable<MediaDetailsRoute> { routeEntry ->
                            val route = routeEntry.toRoute<MediaDetailsRoute>()
                            val featuredMedia by viewModel.featuredMedia.collectAsStateWithLifecycle()
                            val chatMedia by viewModel.chatMedia.collectAsStateWithLifecycle()
                            val groupedHomeEntries by viewModel.groupedHomeEntries.collectAsStateWithLifecycle()
                            val groupedChatEntries by viewModel.groupedChatEntries.collectAsStateWithLifecycle()
                            val sourceItems = if (route.fromChannel) chatMedia else featuredMedia
                            val primaryGrouped = if (route.fromChannel) groupedChatEntries else groupedHomeEntries
                            val fallbackGrouped = if (route.fromChannel) groupedHomeEntries else groupedChatEntries
                            val entry = remember(route.entryKey, primaryGrouped, fallbackGrouped) {
                                primaryGrouped.firstOrNull { it.key == route.entryKey }
                                    ?: fallbackGrouped.firstOrNull { it.key == route.entryKey }
                            }
                            if (entry != null) {
                                MediaDetailsScreen(
                                    entry = entry,
                                    defaultQueue = sourceItems,
                                    onBack = { navController.popBackStack() },
                                    onPlay = { item, queue, startOver ->
                                        viewModel.preparePlayback(item, queue, startOver)
                                        navController.navigate(PlayerRoute)
                                    },
                                    onToggleDownload = viewModel::toggleDownload,
                                    onDeleteCache = viewModel::deleteCachedFile
                                )
                            } else {
                                navController.popBackStack()
                            }
                        }

                        composable<ChannelsRoute> {
                            val chats by viewModel.chats.collectAsStateWithLifecycle()
                            val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
                            val selectedSourceChats by viewModel.selectedSourceChats.collectAsStateWithLifecycle()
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
                            val chatMedia by viewModel.chatMedia.collectAsStateWithLifecycle()
                            val mediaFilter by viewModel.mediaFilter.collectAsStateWithLifecycle()
                            val mediaSearchQuery by viewModel.mediaSearchQuery.collectAsStateWithLifecycle()
                            val isLoadingMedia by viewModel.isLoadingMedia.collectAsStateWithLifecycle()
                            val isLoadingMoreMedia by viewModel.isLoadingMoreMedia.collectAsStateWithLifecycle()
                            val canLoadMoreMedia by viewModel.canLoadMoreMedia.collectAsStateWithLifecycle()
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
                                onOpenDetails = { detailEntry ->
                                    navController.navigate(MediaDetailsRoute(detailEntry.key, fromChannel = true))
                                },
                                onToggleDownload = viewModel::toggleDownload,
                                onDeleteCache = viewModel::deleteCachedFile
                            )
                        }

                        composable<DownloadsRoute> {
                            val featuredMedia by viewModel.featuredMedia.collectAsStateWithLifecycle()
                            val chatMedia by viewModel.chatMedia.collectAsStateWithLifecycle()
                            val combinedMedia = remember(featuredMedia, chatMedia) { featuredMedia + chatMedia }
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
                            val storageBytes by viewModel.storageBytes.collectAsStateWithLifecycle()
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
                            val activePlaylist by viewModel.activePlaylist.collectAsStateWithLifecycle()
                            val activeMediaIndex by viewModel.activeMediaIndex.collectAsStateWithLifecycle()
                            val fileCache by viewModel.fileCache.collectAsStateWithLifecycle()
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
