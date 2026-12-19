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
        // Use larger page size for documents so multi-part split archives (e.g. .zip.001/.002/.003) arrive together
        val docLimit = limit.coerceAtLeast(100)

        val videoDeferred = if (searchVideos) {
            async {
                clientManager.send<TdApi.FoundChatMessages>(
                    TdApi.SearchChatMessages(
                        chatId, null, query, null, fromMessageId, 0, limit, TdApi.SearchMessagesFilterVideo()
                    )
                ).getOrNull()?.messages?.toList().orEmpty()
            }
        } else null

        val docDeferred = if (searchVideos || searchAudio) {
            async {
                clientManager.send<TdApi.FoundChatMessages>(
                    TdApi.SearchChatMessages(
                        chatId, null, query, null, fromMessageId, 0, docLimit, TdApi.SearchMessagesFilterDocument()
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
        val videoMsgs = videoDeferred?.await().orEmpty()
        val docMsgs = docDeferred?.await().orEmpty().toMutableList()
        val audioMsgs = audioDeferred?.await().orEmpty()
        results.addAll(videoMsgs)
        results.addAll(docMsgs)
        results.addAll(audioMsgs)

        // If a multi-part split archive straddles the document page boundary, fetch one extra older page
        if (searchVideos && docMsgs.size >= docLimit) {
            val hasIncompleteTailSplit = docMsgs.takeLast(5).any { msg ->
                val doc = (msg.content as? TdApi.MessageDocument)?.document ?: return@any false
                val info = MediaTitleParser.parseSplitPart(doc.fileName)
                info != null && info.isMultiPartFormat && info.partNumber > 1
            }
            if (hasIncompleteTailSplit) {
                val oldestDocId = docMsgs.minOfOrNull { it.id } ?: 0L
                if (oldestDocId > 0L) {
                    val extraDocs = clientManager.send<TdApi.FoundChatMessages>(
                        TdApi.SearchChatMessages(
                            chatId, null, query, null, oldestDocId, 0, docLimit, TdApi.SearchMessagesFilterDocument()
                        )
                    ).getOrNull()?.messages?.toList().orEmpty()
                    if (extraDocs.isNotEmpty()) {
                        results.addAll(extraDocs)
                    }
                }
            }
        }

        val photoCandidates = photoDeferred?.await()?.toMutableList() ?: mutableListOf()

        var items = buildFilteredMediaItems(results, photoCandidates, chatTitle, filter)

        // Fallback to direct chat history if SearchChatMessages returns empty or returned no documents
        // (common on cold TDLib caches, forum topics, or mixed archive uploads)
        val shouldFallbackToHistory = query.isBlank() && (items.isEmpty() || (searchVideos && docMsgs.isEmpty()))
        if (shouldFallbackToHistory) {
            var historyMsgs = clientManager.send<TdApi.Messages>(
                TdApi.GetChatHistory(chatId, fromMessageId, 0, limit.coerceAtLeast(100), false)
            ).getOrNull()?.messages?.toList().orEmpty()

            if (historyMsgs.size <= 1) {
                // TDLib sometimes returns only the locally cached lastMessage on the very first history call
                historyMsgs = clientManager.send<TdApi.Messages>(
                    TdApi.GetChatHistory(chatId, fromMessageId, 0, limit.coerceAtLeast(100), false)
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
            mapMessageToMediaItem(message, chatTitle, photoCandidates)
        }

        val grouped = groupSplitMediaItems(mappedItems)

        return grouped.filter { item ->
            when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.VIDEO -> item.mediaKind == MediaKind.VIDEO
                MediaFilter.AUDIO -> item.mediaKind == MediaKind.AUDIO
            }
        }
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
                val captionText = content.caption?.text.orEmpty()
                val fileNameForCheck = doc.fileName.ifBlank {
                    captionText.lineSequence().firstOrNull()?.trim().orEmpty()
                }
                val ext = fileNameForCheck.substringAfterLast('.', "").lowercase()
                val splitInfo = MediaTitleParser.parseSplitPart(fileNameForCheck)
                val isSplitVolume = splitInfo != null && (splitInfo.isMultiPartFormat || splitInfo.isCompanionMainVolume)
                val isVideoDoc = doc.mimeType.startsWith("video/") || ext in videoExtensions
                val isAudioDoc = doc.mimeType.startsWith("audio/") || ext in audioExtensions
                if (!isVideoDoc && !isAudioDoc && !isSplitVolume) return null

                val isAudioSplit = splitInfo != null && MediaTitleParser.isKnownAudioExtension(splitInfo.innerExtension)
                val resolvedKind = if (isAudioDoc || isAudioSplit) MediaKind.AUDIO else MediaKind.VIDEO

                val file = doc.document
                val matchedPhoto = if (resolvedKind == MediaKind.VIDEO) {
                    findMatchingTelegramPhoto(message, fileNameForCheck, captionText, photoCandidates)
                } else null
                val thumbFile = doc.thumbnail?.file ?: matchedPhoto
                ensureThumbnailDownloaded(thumbFile)
                val displayTitle = captionText.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }
                    ?: fileNameForCheck.ifBlank { "Media Document" }
                val inferredMime = if (isSplitVolume) {
                    MediaTitleParser.inferSplitMimeType(fileNameForCheck, doc.mimeType)
                } else {
                    doc.mimeType.ifBlank { if (resolvedKind == MediaKind.VIDEO) "video/x-matroska" else "audio/mpeg" }
                }
                TelegramMediaItem(
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = file.id,
                    uniqueFileId = file.remote?.uniqueId ?: "${message.chatId}_${message.id}",
                    title = displayTitle,
                    fileName = fileNameForCheck.ifBlank { "media_${message.id}" },
                    mimeType = inferredMime,
                    mediaKind = resolvedKind,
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

    companion object {
        /**
         * Groups split movie/archive volumes (e.g. .zip.001/.002/.003, .mkv.001/.002, .z01/.zip, .r00/.rar, .part1.rar)
         * into a single unified [TelegramMediaItem] sorted by part order.
         * Unpaired companion .zip/.rar files (with no sibling .z01/.r00 parts) are filtered out so unrelated archives do not clutter chats.
         */
        fun groupSplitMediaItems(items: List<TelegramMediaItem>): List<TelegramMediaItem> {
            val splitGroups = mutableMapOf<String, MutableList<Pair<MediaTitleParser.SplitPartInfo, TelegramMediaItem>>>()
            val singles = mutableListOf<TelegramMediaItem>()

            for (item in items) {
                val splitInfo = MediaTitleParser.parseSplitPart(item.fileName)
                if (splitInfo != null && splitInfo.baseTitle.length >= 2) {
                    splitGroups.getOrPut(splitInfo.groupKey) { mutableListOf() }.add(splitInfo to item)
                } else {
                    singles.add(item)
                }
            }

            val groupedItems = mutableListOf<TelegramMediaItem>()
            for ((_, entries) in splitGroups) {
                // Sort by part number ascending; when duplicate part numbers exist (forwarded twice), keep the newest upload
                val uniqueParts = entries
                    .sortedWith(compareBy<Pair<MediaTitleParser.SplitPartInfo, TelegramMediaItem>> { it.first.partNumber }
                        .thenByDescending { it.second.dateEpochSeconds })
                    .distinctBy { it.first.partNumber }

                val hasAnyMultiPartVolume = uniqueParts.any { it.first.isMultiPartFormat }
                if (!hasAnyMultiPartVolume) {
                    // Drop unpaired standalone .zip / .rar archives (e.g. subtitle packs)
                    continue
                }

                if (uniqueParts.size > 1) {
                    val firstInfo = uniqueParts.first().first
                    val firstItem = uniqueParts.first().second
                    val allFileIds = uniqueParts.map { it.second.fileId }
                    val totalSize = uniqueParts.sumOf { it.second.fileSizeBytes }
                    val totalDownloaded = uniqueParts.sumOf { it.second.downloadedBytes }
                    val cleanTitle = MediaTitleParser.parse(firstItem.title, firstItem.fileName, firstItem.caption)?.cleanTitle
                        ?: firstInfo.baseTitle.replace('.', ' ').replace('_', ' ').trim()
                    val merged = firstItem.copy(
                        title = cleanTitle.ifBlank { firstItem.title },
                        fileSizeBytes = totalSize,
                        downloadedBytes = totalDownloaded,
                        isDownloaded = uniqueParts.all { it.second.isDownloaded },
                        isDownloading = uniqueParts.any { it.second.isDownloading },
                        partFileIds = allFileIds,
                        durationSeconds = uniqueParts.maxOfOrNull { it.second.durationSeconds } ?: 0,
                        dateEpochSeconds = uniqueParts.maxOf { it.second.dateEpochSeconds },
                        thumbnailFileId = firstItem.thumbnailFileId
                            ?: uniqueParts.firstNotNullOfOrNull { it.second.thumbnailFileId },
                        thumbnailPath = firstItem.thumbnailPath
                            ?: uniqueParts.firstNotNullOfOrNull { it.second.thumbnailPath }
                    )
                    groupedItems.add(merged)
                } else {
                    // Keep single split volume (e.g. .001) visible in case remaining parts live in older chat history
                    val soloInfo = uniqueParts.first().first
                    val soloItem = uniqueParts.first().second
                    val cleanTitle = MediaTitleParser.parse(soloItem.title, soloItem.fileName, soloItem.caption)?.cleanTitle
                        ?: soloInfo.baseTitle.replace('.', ' ').replace('_', ' ').trim()
                    singles.add(
                        soloItem.copy(
                            title = cleanTitle.ifBlank { soloItem.title },
                            partFileIds = listOf(soloItem.fileId)
                        )
                    )
                }
            }

            return (groupedItems + singles).sortedByDescending { it.dateEpochSeconds }
        }
    }
}
