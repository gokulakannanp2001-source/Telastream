package com.example.data.model

import androidx.compose.runtime.Immutable

enum class ChatCategory {
    CHANNEL,
    GROUP,
    PRIVATE,
    SAVED
}

enum class MediaKind {
    VIDEO,
    AUDIO
}

enum class MediaFilter {
    ALL,
    VIDEO,
    AUDIO
}

sealed interface TelegramAuthState {
    data object Initializing : TelegramAuthState
    data object CredentialsMissing : TelegramAuthState
    data object WaitPhoneOrQr : TelegramAuthState
    data class WaitQrConfirmation(val link: String) : TelegramAuthState
    data class WaitCode(val hint: String) : TelegramAuthState
    data class WaitPassword(val hint: String) : TelegramAuthState
    data class Ready(val userName: String, val userId: Long, val phone: String?) : TelegramAuthState
    data object LoggedOut : TelegramAuthState
    data class Error(val message: String) : TelegramAuthState
}

@Immutable
data class TelegramChatItem(
    val chatId: Long,
    val title: String,
    val category: ChatCategory,
    val unreadCount: Int = 0,
    val photoFileId: Int? = null,
    val photoLocalPath: String? = null,
    val isPinnedLocally: Boolean = false,
    val lastMessageTimestamp: Long = 0L
)

@Immutable
data class TelegramMediaItem(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val uniqueFileId: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val mediaKind: MediaKind,
    val durationSeconds: Int,
    val width: Int = 0,
    val height: Int = 0,
    val fileSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val isDownloaded: Boolean = false,
    val localPath: String? = null,
    val thumbnailFileId: Int? = null,
    val thumbnailPath: String? = null,
    val posterUrl: String? = null,
    val matchedTitle: String? = null,
    val matchedYear: Int? = null,
    val episodeTag: String? = null,
    val dateEpochSeconds: Long = 0L,
    val chatTitle: String = "",
    val resumePositionMs: Long = 0L,
    val caption: String = "",
    val partFileIds: List<Int> = emptyList()
) {
    val stableKey: String get() = "${chatId}_$messageId"
    val effectiveFileIds: List<Int> get() = partFileIds.ifEmpty { listOf(fileId) }
    val durationMs: Long get() = durationSeconds * 1000L
    val resolutionLabel: String?
        get() = when {
            height >= 2100 -> "4K"
            height >= 1050 -> "1080p"
            height >= 700 -> "720p"
            height > 0 -> "${height}p"
            else -> null
        }
    val downloadProgress: Float
        get() = if (fileSizeBytes > 0L) {
            (downloadedBytes.toFloat() / fileSizeBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

@Immutable
data class FileDownloadState(
    val fileId: Int,
    val totalSize: Long,
    val downloadedSize: Long,
    val downloadedPrefixSize: Long,
    val downloadOffset: Long,
    val isDownloadingActive: Boolean,
    val isDownloadingCompleted: Boolean,
    val localPath: String?
)
