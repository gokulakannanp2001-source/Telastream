package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PlayerPreferences
import com.example.data.local.TeleStreamDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.ChatCategory
import com.example.data.model.FileDownloadState
import com.example.data.model.MediaFilter
import com.example.data.model.MediaKind
import com.example.data.model.TelegramAuthState
import com.example.data.model.TelegramChatItem
import com.example.data.model.TelegramMediaItem
import com.example.data.metadata.PosterMetadataRepository
import com.example.data.metadata.ResolvedPoster
import com.example.data.telegram.TelegramClientManager
import com.example.data.telegram.TelegramMediaRepository
import com.example.util.CatalogEntry
import com.example.util.SeriesGrouper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections

class TeleStreamViewModel(application: Application) : AndroidViewModel(application) {

    val clientManager = TelegramClientManager.getInstance(application.applicationContext)
    private val database = TeleStreamDatabase.getInstance(application.applicationContext)
    private val dao = database.teleStreamDao()
    private val prefsRepo = UserPreferencesRepository(application.applicationContext)
    private val mediaRepo = TelegramMediaRepository(clientManager, dao)
    private val posterRepo = PosterMetadataRepository(dao)

    val authState: StateFlow<TelegramAuthState> = clientManager.authState
    val fileCache: StateFlow<Map<Int, FileDownloadState>> = clientManager.fileCache

    private val completedFilePaths: StateFlow<Map<Int, String>> = fileCache
        .map { files ->
            val paths = HashMap<Int, String>(files.size)
            files.forEach { (id, state) ->
                val path = state.localPath
                if (state.isDownloadingCompleted && !path.isNullOrBlank()) {
                    paths[id] = path
                }
            }
            paths
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val watchHistory: StateFlow<List<WatchHistoryEntity>> = dao.observeWatchHistory()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pinnedChatIds: StateFlow<Set<Long>> = dao.observePinnedChats()
        .map { list -> list.map { it.chatId }.toSet() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val preferences: StateFlow<PlayerPreferences> = prefsRepo.preferences
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerPreferences())

    private val _rawChats = MutableStateFlow<List<TelegramChatItem>>(emptyList())
    private val _selectedCategory = MutableStateFlow<ChatCategory?>(null)
    val selectedCategory: StateFlow<ChatCategory?> = _selectedCategory.asStateFlow()

    val allChats: StateFlow<List<TelegramChatItem>> = combine(
        _rawChats,
        pinnedChatIds,
        completedFilePaths
    ) { list, pinned, completedPaths ->
        list.map { chat ->
            val updatedPhoto = chat.photoFileId?.let { completedPaths[it] } ?: chat.photoLocalPath
            val isPinned = chat.chatId in pinned
            if (chat.isPinnedLocally == isPinned && chat.photoLocalPath == updatedPhoto) {
                chat
            } else {
                chat.copy(
                    isPinnedLocally = isPinned,
                    photoLocalPath = updatedPhoto
                )
            }
        }.sortedWith(
            compareByDescending<TelegramChatItem> { it.isPinnedLocally }
                .thenByDescending { it.lastMessageTimestamp }
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedSourceChats: StateFlow<List<TelegramChatItem>> = allChats
        .map { list -> list.filter { it.isPinnedLocally } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chats: StateFlow<List<TelegramChatItem>> = combine(
        allChats,
        _selectedCategory
    ) { list, category ->
        if (category == null) list else list.filter { it.category == category }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _resolvedPosters = MutableStateFlow<Map<String, ResolvedPoster>>(emptyMap())
    private val pendingPosterKeys = Collections.synchronizedSet(mutableSetOf<String>())

    private val _featuredMedia = MutableStateFlow<List<TelegramMediaItem>>(emptyList())
    val featuredMedia: StateFlow<List<TelegramMediaItem>> = combine(
        _featuredMedia,
        fileCache,
        _resolvedPosters
    ) { items, files, posters ->
        items.mergeFileAndPosterUpdates(files, posters)
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groupedHomeEntries: StateFlow<List<CatalogEntry>> = featuredMedia
        .map { items ->
            val videoItems = items.filter { it.mediaKind == MediaKind.VIDEO }
            SeriesGrouper.group(videoItems.ifEmpty { items })
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedChat = MutableStateFlow<TelegramChatItem?>(null)
    val selectedChat: StateFlow<TelegramChatItem?> = _selectedChat.asStateFlow()

    private val _rawChatMedia = MutableStateFlow<List<TelegramMediaItem>>(emptyList())
    private val _mediaFilter = MutableStateFlow(MediaFilter.ALL)
    val mediaFilter: StateFlow<MediaFilter> = _mediaFilter.asStateFlow()

    private val _mediaSearchQuery = MutableStateFlow("")
    val mediaSearchQuery: StateFlow<String> = _mediaSearchQuery.asStateFlow()

    val chatMedia: StateFlow<List<TelegramMediaItem>> = combine(
        _rawChatMedia,
        fileCache,
        _resolvedPosters
    ) { items, files, posters ->
        items.mergeFileAndPosterUpdates(files, posters)
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groupedChatEntries: StateFlow<List<CatalogEntry>> = chatMedia
        .map { items -> SeriesGrouper.group(items) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isLoadingChats = MutableStateFlow(false)
    val isLoadingChats: StateFlow<Boolean> = _isLoadingChats.asStateFlow()

    private val _isLoadingFeatured = MutableStateFlow(false)
    val isLoadingHome: StateFlow<Boolean> = combine(_isLoadingChats, _isLoadingFeatured) { chatsBusy, featuredBusy ->
        chatsBusy || featuredBusy
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _isLoadingMedia = MutableStateFlow(false)
    val isLoadingMedia: StateFlow<Boolean> = _isLoadingMedia.asStateFlow()

    private val _isLoadingMoreMedia = MutableStateFlow(false)
    val isLoadingMoreMedia: StateFlow<Boolean> = _isLoadingMoreMedia.asStateFlow()

    private val _canLoadMoreMedia = MutableStateFlow(false)
    val canLoadMoreMedia: StateFlow<Boolean> = _canLoadMoreMedia.asStateFlow()

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _activePlaylist = MutableStateFlow<List<TelegramMediaItem>>(emptyList())
    val activePlaylist: StateFlow<List<TelegramMediaItem>> = _activePlaylist.asStateFlow()

    private val _activeMediaIndex = MutableStateFlow(0)
    val activeMediaIndex: StateFlow<Int> = _activeMediaIndex.asStateFlow()

    private val _storageBytes = MutableStateFlow(0L)
    val storageBytes: StateFlow<Long> = _storageBytes.asStateFlow()

    private var mediaLoadJob: Job? = null

    init {
        clientManager.initialize()
        viewModelScope.launch {
            authState.collect { state ->
                if (state is TelegramAuthState.Ready && _rawChats.value.isEmpty()) {
                    refreshLibrary()
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                kotlinx.coroutines.delay(45_000L)
                val limit = preferences.value.cacheLimitMb
                if (limit > 0) {
                    clientManager.optimizeStorage(limitMb = limit, protectRecentSeconds = 0)
                    _storageBytes.value = clientManager.getTdlibStorageBytes()
                }
            }
        }
    }

    fun saveTelegramCredentials(apiId: Int, apiHash: String) {
        clearAuthError()
        clientManager.saveCredentialsAndInitialize(apiId, apiHash)
    }

    fun requestQrLogin() {
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            clientManager.requestQrCodeAuth().onFailure {
                _authError.value = it.message ?: "Could not generate QR code"
            }
            _authBusy.value = false
        }
    }

    fun submitPhoneNumber(phone: String) {
        if (phone.isBlank()) {
            _authError.value = "Enter a valid phone number with country code"
            return
        }
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            clientManager.submitPhoneNumber(phone).onFailure {
                _authError.value = it.message ?: "Phone verification failed"
            }
            _authBusy.value = false
        }
    }

    fun submitAuthCode(code: String) {
        if (code.isBlank()) {
            _authError.value = "Enter the verification code sent to Telegram"
            return
        }
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            clientManager.submitAuthCode(code).onFailure {
                _authError.value = it.message ?: "Invalid verification code"
            }
            _authBusy.value = false
        }
    }

    fun submitPassword(password: String) {
        if (password.isBlank()) {
            _authError.value = "Enter your 2FA cloud password"
            return
        }
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            clientManager.submitPassword(password).onFailure {
                _authError.value = it.message ?: "Incorrect password"
            }
            _authBusy.value = false
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun logOut() {
        viewModelScope.launch {
            clientManager.logOut()
            _rawChats.value = emptyList()
            _featuredMedia.value = emptyList()
            _rawChatMedia.value = emptyList()
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingChats.value = true
            val selectedIds = dao.getPinnedChatIds().toSet()
            val result = mediaRepo.loadChats(selectedIds)
            result.onSuccess { loadedChats ->
                _rawChats.value = loadedChats
                val featured = mediaRepo.loadFeaturedRecentMedia(loadedChats)
                _featuredMedia.value = featured
                enqueuePosterResolution(featured)
            }
            val limitMb = preferences.value.cacheLimitMb
            if (limitMb > 0) {
                clientManager.optimizeStorage(limitMb = limitMb, protectRecentSeconds = 120)
            }
            _storageBytes.value = clientManager.getTdlibStorageBytes()
            _isLoadingChats.value = false
        }
    }

    fun selectCategory(category: ChatCategory?) {
        _selectedCategory.value = category
    }

    fun openChat(chat: TelegramChatItem) {
        _selectedChat.value = chat
        _mediaSearchQuery.value = ""
        _mediaFilter.value = MediaFilter.ALL
        _canLoadMoreMedia.value = false
        loadSelectedChatMedia()
    }

    fun setMediaFilter(filter: MediaFilter) {
        _mediaFilter.value = filter
        loadSelectedChatMedia()
    }

    fun setMediaSearchQuery(query: String) {
        _mediaSearchQuery.value = query
        loadSelectedChatMedia()
    }

    fun loadSelectedChatMedia() {
        val chat = _selectedChat.value ?: return
        mediaLoadJob?.cancel()
        mediaLoadJob = viewModelScope.launch(Dispatchers.IO) {
            _isLoadingMedia.value = true
            _isLoadingMoreMedia.value = false
            mediaRepo.loadMediaForChat(
                chatId = chat.chatId,
                chatTitle = chat.title,
                filter = _mediaFilter.value,
                query = _mediaSearchQuery.value,
                fromMessageId = 0L,
                limit = 50
            ).onSuccess { items ->
                _rawChatMedia.value = items
                _canLoadMoreMedia.value = items.size >= 15
                enqueuePosterResolution(items)
            }
            _isLoadingMedia.value = false
        }
    }

    fun loadMoreChatMedia() {
        val chat = _selectedChat.value ?: return
        val current = _rawChatMedia.value
        val oldestId = current.minOfOrNull { it.messageId } ?: return
        if (_isLoadingMoreMedia.value || _isLoadingMedia.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingMoreMedia.value = true
            mediaRepo.loadMediaForChat(
                chatId = chat.chatId,
                chatTitle = chat.title,
                filter = _mediaFilter.value,
                query = _mediaSearchQuery.value,
                fromMessageId = oldestId,
                limit = 50
            ).onSuccess { olderItems ->
                val merged = (current + olderItems).distinctBy { it.stableKey }
                _canLoadMoreMedia.value = merged.size > current.size && olderItems.isNotEmpty()
                _rawChatMedia.value = merged
                enqueuePosterResolution(olderItems)
            }
            _isLoadingMoreMedia.value = false
        }
    }

    fun togglePinChat(chat: TelegramChatItem) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingFeatured.value = true
            try {
                mediaRepo.togglePinnedChat(chat.chatId, chat.title)
                reloadFeaturedFromSelectedChats()
            } finally {
                _isLoadingFeatured.value = false
            }
        }
    }

    fun clearSelectedChannels() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearPinnedChats()
            _rawChats.update { list -> list.map { it.copy(isPinnedLocally = false) } }
            _featuredMedia.value = emptyList()
        }
    }

    private suspend fun reloadFeaturedFromSelectedChats() {
        _isLoadingFeatured.value = true
        try {
            val selectedIds = dao.getPinnedChatIds().toSet()
            val updatedRaw = _rawChats.value.map { it.copy(isPinnedLocally = it.chatId in selectedIds) }
            _rawChats.value = updatedRaw
            val featured = mediaRepo.loadFeaturedRecentMedia(updatedRaw)
            _featuredMedia.value = featured
            enqueuePosterResolution(featured)
        } finally {
            _isLoadingFeatured.value = false
        }
    }

    fun toggleDownload(item: TelegramMediaItem) {
        if (item.isDownloading) {
            mediaRepo.cancelDownload(item.fileId)
        } else if (!item.isDownloaded) {
            mediaRepo.startBackgroundDownload(item.fileId)
        }
    }

    fun deleteCachedFile(fileId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepo.deleteCachedFile(fileId)
            _storageBytes.value = clientManager.getTdlibStorageBytes()
        }
    }

    fun preparePlayback(
        item: TelegramMediaItem,
        queue: List<TelegramMediaItem>,
        startFromBeginning: Boolean = false
    ) {
        val baseQueue = queue.ifEmpty { listOf(item) }
        val resolvedQueue = if (startFromBeginning) {
            baseQueue.map {
                if (it.stableKey == item.stableKey) it.copy(resumePositionMs = 0L) else it
            }
        } else baseQueue
        val index = resolvedQueue.indexOfFirst { it.stableKey == item.stableKey }.coerceAtLeast(0)
        _activePlaylist.value = resolvedQueue
        _activeMediaIndex.value = index
    }

    fun historyEntryToMediaItem(entry: WatchHistoryEntity): TelegramMediaItem {
        val liveMatch = (featuredMedia.value + chatMedia.value)
            .firstOrNull { it.stableKey == entry.stableKey }
        if (liveMatch != null) {
            return liveMatch.copy(resumePositionMs = entry.positionMs)
        }
        val fileState = fileCache.value[entry.fileId]
        val posterMeta = _resolvedPosters.value[entry.stableKey]
        return TelegramMediaItem(
            chatId = entry.chatId,
            messageId = entry.messageId,
            fileId = entry.fileId,
            uniqueFileId = entry.stableKey,
            title = entry.title,
            fileName = entry.title,
            mimeType = entry.mimeType,
            mediaKind = runCatching { MediaKind.valueOf(entry.mediaKind) }.getOrDefault(MediaKind.VIDEO),
            durationSeconds = (entry.durationMs / 1000L).toInt(),
            width = entry.width,
            height = entry.height,
            fileSizeBytes = entry.fileSizeBytes,
            downloadedBytes = fileState?.downloadedSize ?: 0L,
            isDownloading = fileState?.isDownloadingActive ?: false,
            isDownloaded = fileState?.isDownloadingCompleted ?: false,
            localPath = fileState?.localPath,
            thumbnailPath = entry.thumbnailPath,
            posterUrl = posterMeta?.posterUrl ?: entry.posterUrl,
            matchedTitle = posterMeta?.matchedTitle,
            matchedYear = posterMeta?.matchedYear,
            episodeTag = posterMeta?.episodeTag,
            chatTitle = entry.chatTitle,
            resumePositionMs = entry.positionMs
        )
    }

    fun playFromHistory(entry: WatchHistoryEntity, startFromBeginning: Boolean = false) {
        val item = historyEntryToMediaItem(entry).let {
            if (startFromBeginning) it.copy(resumePositionMs = 0L) else it
        }
        val remainingQueue = featuredMedia.value.filter { it.stableKey != item.stableKey }
        _activePlaylist.value = listOf(item) + remainingQueue
        _activeMediaIndex.value = 0
    }

    fun skipToIndex(index: Int) {
        val list = _activePlaylist.value
        if (index in list.indices) {
            _activeMediaIndex.value = index
        }
    }

    fun saveWatchProgress(item: TelegramMediaItem, positionMs: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepo.saveWatchProgress(item, positionMs, durationMs)
        }
    }

    fun removeHistoryItem(stableKey: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteHistoryItem(stableKey)
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearWatchHistory()
        }
    }

    fun updateSeekIncrement(seconds: Int) {
        viewModelScope.launch { prefsRepo.setSeekIncrement(seconds) }
    }

    fun updateDefaultSpeed(speed: Float) {
        viewModelScope.launch { prefsRepo.setDefaultSpeed(speed) }
    }

    fun updateAutoPlayNext(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoPlayNext(enabled) }
    }

    fun updateShowDebugHud(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowDebugHud(enabled) }
    }

    fun updateUseTvLayout(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setUseTvLayout(enabled) }
    }

    fun updateCacheLimitMb(limitMb: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setCacheLimitMb(limitMb)
            if (limitMb > 0) {
                clientManager.optimizeStorage(limitMb = limitMb, protectRecentSeconds = 5)
            }
            _storageBytes.value = clientManager.getTdlibStorageBytes()
        }
    }

    fun cleanCacheNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val limitMb = preferences.value.cacheLimitMb
            clientManager.optimizeStorage(limitMb = limitMb, protectRecentSeconds = 0)
            _storageBytes.value = clientManager.getTdlibStorageBytes()
        }
    }

    fun enforceCacheLimitOnPlayerExit() {
        viewModelScope.launch(Dispatchers.IO) {
            val limitMb = preferences.value.cacheLimitMb
            if (limitMb > 0) {
                clientManager.optimizeStorage(limitMb = limitMb, protectRecentSeconds = 0)
            }
            _storageBytes.value = clientManager.getTdlibStorageBytes()
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch(Dispatchers.IO) {
            _storageBytes.value = clientManager.getTdlibStorageBytes()
        }
    }

    private fun enqueuePosterResolution(items: List<TelegramMediaItem>) {
        items.asSequence()
            .filter { it.mediaKind == MediaKind.VIDEO }
            .forEach { item ->
                val key = item.stableKey
                if (_resolvedPosters.value.containsKey(key) || !pendingPosterKeys.add(key)) {
                    return@forEach
                }
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val resolved = posterRepo.resolvePosterForItem(item)
                        if (resolved != null) {
                            _resolvedPosters.update { current -> current + (key to resolved) }
                        }
                    } finally {
                        pendingPosterKeys.remove(key)
                    }
                }
            }
    }

    private fun List<TelegramMediaItem>.mergeFileAndPosterUpdates(
        files: Map<Int, FileDownloadState>,
        posters: Map<String, ResolvedPoster>
    ): List<TelegramMediaItem> {
        var anyChanged = false
        val merged = map { item ->
            val fileUpdate = files[item.fileId]
            val thumbUpdate = item.thumbnailFileId?.let { files[it] }
            val posterUpdate = posters[item.stableKey]

            val downloadedBytes = fileUpdate?.downloadedSize ?: item.downloadedBytes
            val isDownloading = fileUpdate?.isDownloadingActive ?: item.isDownloading
            val isDownloaded = fileUpdate?.isDownloadingCompleted ?: item.isDownloaded
            val localPath = fileUpdate?.localPath ?: item.localPath
            val thumbnailPath = thumbUpdate?.takeIf { it.isDownloadingCompleted }?.localPath ?: item.thumbnailPath
            val posterUrl = posterUpdate?.posterUrl ?: item.posterUrl
            val matchedTitle = posterUpdate?.matchedTitle ?: item.matchedTitle
            val matchedYear = posterUpdate?.matchedYear ?: item.matchedYear
            val episodeTag = posterUpdate?.episodeTag ?: item.episodeTag

            if (downloadedBytes == item.downloadedBytes &&
                isDownloading == item.isDownloading &&
                isDownloaded == item.isDownloaded &&
                localPath == item.localPath &&
                thumbnailPath == item.thumbnailPath &&
                posterUrl == item.posterUrl &&
                matchedTitle == item.matchedTitle &&
                matchedYear == item.matchedYear &&
                episodeTag == item.episodeTag
            ) {
                item
            } else {
                anyChanged = true
                item.copy(
                    downloadedBytes = downloadedBytes,
                    isDownloading = isDownloading,
                    isDownloaded = isDownloaded,
                    localPath = localPath,
                    thumbnailPath = thumbnailPath,
                    posterUrl = posterUrl,
                    matchedTitle = matchedTitle,
                    matchedYear = matchedYear,
                    episodeTag = episodeTag
                )
            }
        }
        return if (anyChanged) merged else this
    }
}
