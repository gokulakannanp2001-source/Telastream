package com.example.data.telegram

import com.example.data.local.PinnedChatEntity
import com.example.data.local.TeleStreamDao
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.ChatCategory
import com.example.data.model.MediaFilter
import com.example.data.model.MediaKind
import com.example.data.model.TelegramChatItem
import com.example.data.model.TelegramMediaItem
import com.example.util.MediaTitleParser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.drinkless.tdlib.TdApi
import kotlin.math.abs

class TelegramMediaRepository(
    private val clientManager: TelegramClientManager,
    private val dao: TeleStreamDao
) {
    private val videoExtensions = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "ts", "flv", "wmv", "mpg", "mpeg", "3gp", "m2ts", "mts"
    )
    private val audioExtensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav")

    suspend fun loadChats(pinnedIds: Set<Long>): Result<List<TelegramChatItem>> {
        clientManager.send(TdApi.LoadChats(TdApi.ChatListMain(), 50))
        val chatsResult = clientManager.send(TdApi.GetChats(TdApi.ChatListMain(), 60))
        return chatsResult.map { chats ->
            coroutineScope {
                chats.chatIds.map { chatId ->
                    async { fetchChatItem(chatId, chatId in pinnedIds) }
                }.awaitAll().filterNotNull()
            }
        }
    }

    private suspend fun fetchChatItem(chatId: Long, isPinned: Boolean): TelegramChatItem? {
        val chat = clientManager.send(TdApi.GetChat(chatId)).getOrNull() ?: return null
        val category = when (val type = chat.type) {
            is TdApi.ChatTypeSupergroup -> if (type.isChannel) ChatCategory.CHANNEL else ChatCategory.GROUP
            is TdApi.ChatTypeBasicGroup -> ChatCategory.GROUP
            is TdApi.ChatTypePrivate -> {
                if (type.userId == clientManager.currentUserId) ChatCategory.SAVED else ChatCategory.PRIVATE
            }
            else -> ChatCategory.PRIVATE
        }
        val photoFile = chat.photo?.small
        if (photoFile != null && photoFile.local?.isDownloadingCompleted != true) {
            clientManager.sendFireAndForget(TdApi.DownloadFile(photoFile.id, 4, 0, 0, false))
        }
        return TelegramChatItem(
            chatId = chat.id,
            title = chat.title.ifBlank { "Untitled Chat" },
            category = category,
            unreadCount = chat.unreadCount,
            photoFileId = photoFile?.id,
            photoLocalPath = photoFile?.local?.path?.takeIf {
                photoFile.local?.isDownloadingCompleted == true && it.isNotBlank()
            },
            isPinnedLocally = isPinned,
            lastMessageTimestamp = chat.lastMessage?.date?.toLong() ?: 0L
        )
    }

    suspend fun loadMediaForChat(
        chatId: Long,
        chatTitle: String,
        filter: MediaFilter = MediaFilter.ALL,
        query: String = "",
        fromMessageId: Long = 0L,
        limit: Int = 50
    ): Result<List<TelegramMediaItem>> = coroutineScope {
        val searchVideos = filter == MediaFilter.ALL || filter == MediaFilter.VIDEO
        val searchAudio = filter == MediaFilter.ALL || filter == MediaFilter.AUDIO

        val videoDeferred = if (searchVideos) {
            async {
                clientManager.send<TdApi.FoundChatMessages>(
                    TdApi.SearchChatMessages(
                        chatId, null, query, null, fromMessageId, 0, limit, TdApi.SearchMessagesFilterVideo()
                    )
                ).getOrNull()?.messages?.toList().orEmpty()
            }
        } else null

        val docDeferred = if (searchVideos) {
            async {
                clientManager.send<TdApi.FoundChatMessages>(
                    TdApi.SearchChatMessages(
                        chatId, null, query, null, fromMessageId, 0, limit, TdApi.SearchMessagesFilterDocument()
                    )
                ).getOrNull()?.messages?.toList().orEmpty()
            }
        } else null

        val audioDeferred = if (searchAudio) {
            async {
                clientManager.send<TdApi.FoundChatMessages>(
                    TdApi.SearchChatMessages(
                        chatId, null, query, null, fromMessageId, 0, limit, TdApi.SearchMessagesFilterAudio()
                    )
                ).getOrNull()?.messages?.toList().orEmpty()
            }
        } else null

        val photoDeferred = if (searchVideos) {
            async {
                clientManager.send<TdApi.FoundChatMessages>(
                    TdApi.SearchChatMessages(
                        chatId, null, "", null, fromMessageId, 0, limit, TdApi.SearchMessagesFilterPhoto()
                    )
                ).getOrNull()?.messages?.toList().orEmpty()
            }
        } else null

        val results = mutableListOf<TdApi.Message>()
        videoDeferred?.await()?.let { results.addAll(it) }
        docDeferred?.await()?.let { results.addAll(it) }
        audioDeferred?.await()?.let { results.addAll(it) }

        val photoCandidates = photoDeferred?.await()?.toMutableList() ?: mutableListOf()

        var items = buildFilteredMediaItems(results, photoCandidates, chatTitle, filter)

        // Fallback to direct chat history if SearchChatMessages returns empty (e.g. cold cache, forum topics, or mixed doc types)
        if (items.isEmpty() && query.isBlank()) {
            var historyMsgs = clientManager.send<TdApi.Messages>(
                TdApi.GetChatHistory(chatId, fromMessageId, 0, limit.coerceAtLeast(50), false)
            ).getOrNull()?.messages?.toList().orEmpty()

            if (historyMsgs.size <= 1) {
                // TDLib sometimes returns only the locally cached lastMessage on the very first history call
                historyMsgs = clientManager.send<TdApi.Messages>(
                    TdApi.GetChatHistory(chatId, fromMessageId, 0, limit.coerceAtLeast(50), false)
                ).getOrNull()?.messages?.toList().orEmpty()
            }

            if (historyMsgs.isNotEmpty()) {
                photoCandidates.addAll(historyMsgs.filter { it.content is TdApi.MessagePhoto })
                val mergedMsgs = (results + historyMsgs).distinctBy { it.id }
                items = buildFilteredMediaItems(mergedMsgs, photoCandidates.distinctBy { it.id }, chatTitle, filter)
            }
        }

        Result.success(items)
    }

    private suspend fun buildFilteredMediaItems(
        messages: List<TdApi.Message>,
        photoCandidates: List<TdApi.Message>,
        chatTitle: String,
        filter: MediaFilter
    ): List<TelegramMediaItem> {
        val deduplicated = messages.distinctBy { it.id }.sortedByDescending { it.date }
        val mappedItems = deduplicated.mapNotNull { message ->
            mapMessageToMediaItem(message, chatTitle, photoCandidates)?.takeIf { item ->
                when (filter) {
                    MediaFilter.ALL -> true
                    MediaFilter.VIDEO -> item.mediaKind == MediaKind.VIDEO
                    MediaFilter.AUDIO -> item.mediaKind == MediaKind.AUDIO
                }
            }
        }

        val splitGroups = mutableMapOf<String, MutableList<Pair<Int, TelegramMediaItem>>>()
        val singles = mutableListOf<TelegramMediaItem>()

        for (item in mappedItems) {
            val splitInfo = MediaTitleParser.parseSplitPart(item.fileName)
            if (splitInfo != null && splitInfo.baseTitle.length >= 2) {
                val groupKey = splitInfo.baseTitle.lowercase()
                splitGroups.getOrPut(groupKey) { mutableListOf() }.add(splitInfo.partNumber to item)
            } else {
                singles.add(item)
            }
        }

        val groupedItems = mutableListOf<TelegramMediaItem>()
        for ((_, parts) in splitGroups) {
            val sortedParts = parts.sortedBy { it.first }
            if (sortedParts.size > 1) {
                val firstItem = sortedParts.first().second
                val allFileIds = sortedParts.map { it.second.fileId }
                val totalSize = sortedParts.sumOf { it.second.fileSizeBytes }
                val merged = firstItem.copy(
                    title = MediaTitleParser.parse(firstItem.title, firstItem.fileName, firstItem.caption)?.cleanTitle ?: firstItem.title,
                    fileSizeBytes = totalSize,
                    partFileIds = allFileIds,
                    durationSeconds = sortedParts.maxOfOrNull { it.second.durationSeconds } ?: 0
                )
                groupedItems.add(merged)
            } else {
                singles.add(sortedParts.first().second)
            }
        }

        return (groupedItems + singles).sortedByDescending { it.dateEpochSeconds }
    }

    suspend fun loadFeaturedRecentMedia(chats: List<TelegramChatItem>): List<TelegramMediaItem> {
        val selectedChats = chats
            .filter { it.isPinnedLocally }
            .sortedByDescending { it.lastMessageTimestamp }
        if (selectedChats.isEmpty()) {
            return emptyList()
        }
        return coroutineScope {
            selectedChats.map { chat ->
                async {
                    loadMediaForChat(
                        chatId = chat.chatId,
                        chatTitle = chat.title,
                        filter = MediaFilter.ALL,
                        limit = 50
                    ).getOrDefault(emptyList())
                }
            }.awaitAll()
                .flatten()
                .distinctBy { it.stableKey }
                .sortedByDescending { it.dateEpochSeconds }
                .take(40)
        }
    }

    private suspend fun mapMessageToMediaItem(
        message: TdApi.Message,
        chatTitle: String,
        photoCandidates: List<TdApi.Message>
    ): TelegramMediaItem? {
        val item = when (val content = message.content) {
            is TdApi.MessageVideo -> {
                val video = content.video
                val file = video.video
                val captionText = content.caption?.text.orEmpty()
                val matchedPhoto = findMatchingTelegramPhoto(message, video.fileName, captionText, photoCandidates)
                val thumbFile = video.thumbnail?.file ?: matchedPhoto
                ensureThumbnailDownloaded(thumbFile)
                val displayTitle = captionText.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }
                    ?: video.fileName.ifBlank { "Telegram Video" }
                TelegramMediaItem(
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = file.id,
                    uniqueFileId = file.remote?.uniqueId ?: "${message.chatId}_${message.id}",
                    title = displayTitle,
                    fileName = video.fileName.ifBlank { "video_${message.id}.mp4" },
                    mimeType = video.mimeType.ifBlank { "video/mp4" },
                    mediaKind = MediaKind.VIDEO,
                    durationSeconds = video.duration,
                    width = video.width,
                    height = video.height,
                    fileSizeBytes = file.expectedSize.takeIf { it > 0 } ?: file.size,
                    downloadedBytes = file.local?.downloadedSize ?: 0L,
                    isDownloading = file.local?.isDownloadingActive ?: false,
                    isDownloaded = file.local?.isDownloadingCompleted ?: false,
                    localPath = file.local?.path?.takeIf { it.isNotBlank() },
                    thumbnailFileId = thumbFile?.id,
                    thumbnailPath = thumbFile?.local?.path?.takeIf {
                        thumbFile.local?.isDownloadingCompleted == true && it.isNotBlank()
                    },
                    dateEpochSeconds = message.date.toLong(),
                    chatTitle = chatTitle,
                    caption = captionText
                )
            }

            is TdApi.MessageDocument -> {
                val doc = content.document
                val ext = doc.fileName.substringAfterLast('.', "").lowercase()
                val isVideoDoc = doc.mimeType.startsWith("video/") || ext in videoExtensions
                val isAudioDoc = doc.mimeType.startsWith("audio/") || ext in audioExtensions
                if (!isVideoDoc && !isAudioDoc) return null

                val file = doc.document
                val captionText = content.caption?.text.orEmpty()
                val matchedPhoto = if (isVideoDoc) {
                    findMatchingTelegramPhoto(message, doc.fileName, captionText, photoCandidates)
                } else null
                val thumbFile = doc.thumbnail?.file ?: matchedPhoto
                ensureThumbnailDownloaded(thumbFile)
                val displayTitle = captionText.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }
                    ?: doc.fileName.ifBlank { "Media Document" }
                TelegramMediaItem(
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = file.id,
                    uniqueFileId = file.remote?.uniqueId ?: "${message.chatId}_${message.id}",
                    title = displayTitle,
                    fileName = doc.fileName.ifBlank { "media_${message.id}" },
                    mimeType = doc.mimeType.ifBlank { if (isVideoDoc) "video/x-matroska" else "audio/mpeg" },
                    mediaKind = if (isVideoDoc) MediaKind.VIDEO else MediaKind.AUDIO,
                    durationSeconds = 0,
                    fileSizeBytes = file.expectedSize.takeIf { it > 0 } ?: file.size,
                    downloadedBytes = file.local?.downloadedSize ?: 0L,
                    isDownloading = file.local?.isDownloadingActive ?: false,
                    isDownloaded = file.local?.isDownloadingCompleted ?: false,
                    localPath = file.local?.path?.takeIf { it.isNotBlank() },
                    thumbnailFileId = thumbFile?.id,
                    thumbnailPath = thumbFile?.local?.path?.takeIf {
                        thumbFile.local?.isDownloadingCompleted == true && it.isNotBlank()
                    },
                    dateEpochSeconds = message.date.toLong(),
                    chatTitle = chatTitle,
                    caption = captionText
                )
            }

            is TdApi.MessageAudio -> {
                val audio = content.audio
                val file = audio.audio
                val thumbFile = audio.albumCoverThumbnail?.file
                ensureThumbnailDownloaded(thumbFile)
                val displayTitle = listOf(audio.performer, audio.title)
                    .filter { it.isNotBlank() }
                    .joinToString(" — ")
                    .ifBlank { audio.fileName.ifBlank { "Telegram Audio" } }
                TelegramMediaItem(
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = file.id,
                    uniqueFileId = file.remote?.uniqueId ?: "${message.chatId}_${message.id}",
                    title = displayTitle,
                    fileName = audio.fileName.ifBlank { "audio_${message.id}.mp3" },
                    mimeType = audio.mimeType.ifBlank { "audio/mpeg" },
                    mediaKind = MediaKind.AUDIO,
                    durationSeconds = audio.duration,
                    fileSizeBytes = file.expectedSize.takeIf { it > 0 } ?: file.size,
                    downloadedBytes = file.local?.downloadedSize ?: 0L,
                    isDownloading = file.local?.isDownloadingActive ?: false,
                    isDownloaded = file.local?.isDownloadingCompleted ?: false,
                    localPath = file.local?.path?.takeIf { it.isNotBlank() },
                    thumbnailFileId = thumbFile?.id,
                    thumbnailPath = thumbFile?.local?.path?.takeIf {
                        thumbFile.local?.isDownloadingCompleted == true && it.isNotBlank()
                    },
                    dateEpochSeconds = message.date.toLong(),
                    chatTitle = chatTitle,
                    caption = content.caption?.text.orEmpty()
                )
            }

            else -> null
        } ?: return null

        val resumeMs = dao.getResumePosition(item.stableKey) ?: 0L
        return item.copy(resumePositionMs = resumeMs)
    }

    private fun findMatchingTelegramPhoto(
        mediaMessage: TdApi.Message,
        fileName: String,
        caption: String,
        photoMessages: List<TdApi.Message>
    ): TdApi.File? {
        if (photoMessages.isEmpty()) return null

        val albumId = mediaMessage.mediaAlbumId
        val albumPhoto = if (albumId != 0L) {
            photoMessages.firstOrNull { it.mediaAlbumId == albumId }
        } else null

        val parsedTitle = runCatching {
            MediaTitleParser.parse(caption, fileName, caption)?.cleanTitle?.lowercase()
        }.getOrNull()

        val chosenMsg = albumPhoto ?: run {
            val captionMatched = if (!parsedTitle.isNullOrBlank() && parsedTitle.length >= 3) {
                photoMessages.firstOrNull { msg ->
                    val photoCaption = (msg.content as? TdApi.MessagePhoto)?.caption?.text.orEmpty().lowercase()
                    photoCaption.contains(parsedTitle)
                }
            } else null

            captionMatched ?: photoMessages
                .filter { abs(mediaMessage.date - it.date) <= 180 }
                .minByOrNull { abs(mediaMessage.date - it.date) }
        } ?: return null

        val photo = (chosenMsg.content as? TdApi.MessagePhoto)?.photo ?: return null
        return photo.sizes.lastOrNull()?.photo ?: photo.sizes.firstOrNull()?.photo
    }

    private fun ensureThumbnailDownloaded(thumbFile: TdApi.File?) {
        if (thumbFile != null && thumbFile.local?.isDownloadingCompleted != true) {
            clientManager.sendFireAndForget(TdApi.DownloadFile(thumbFile.id, 8, 0, 0, false))
        }
    }

    fun startBackgroundDownload(fileId: Int) {
        clientManager.sendFireAndForget(TdApi.DownloadFile(fileId, 16, 0, 0, false))
    }

    fun cancelDownload(fileId: Int) {
        clientManager.sendFireAndForget(TdApi.CancelDownloadFile(fileId, false))
    }

    suspend fun deleteCachedFile(fileId: Int) {
        clientManager.send(TdApi.DeleteFile(fileId))
    }

    suspend fun saveWatchProgress(item: TelegramMediaItem, positionMs: Long, durationMs: Long) {
        val safeDuration = durationMs.coerceAtLeast(item.durationMs)
        dao.upsertWatchHistory(
            WatchHistoryEntity(
                stableKey = item.stableKey,
                chatId = item.chatId,
                messageId = item.messageId,
                fileId = item.fileId,
                title = item.title,
                chatTitle = item.chatTitle,
                mediaKind = item.mediaKind.name,
                durationMs = safeDuration,
                positionMs = positionMs.coerceAtLeast(0L),
                fileSizeBytes = item.fileSizeBytes,
                thumbnailPath = item.thumbnailPath,
                posterUrl = item.posterUrl,
                mimeType = item.mimeType,
                width = item.width,
                height = item.height,
                lastWatchedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun togglePinnedChat(chatId: Long, title: String) {
        if (dao.isPinned(chatId)) {
            dao.unpinChat(chatId)
        } else {
            dao.pinChat(PinnedChatEntity(chatId = chatId, title = title, pinnedAt = System.currentTimeMillis()))
        }
    }
}
