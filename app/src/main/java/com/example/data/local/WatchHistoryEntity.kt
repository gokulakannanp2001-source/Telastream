package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey val stableKey: String,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val title: String,
    val chatTitle: String,
    val mediaKind: String,
    val durationMs: Long,
    val positionMs: Long,
    val fileSizeBytes: Long,
    val thumbnailPath: String?,
    val posterUrl: String? = null,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val lastWatchedAt: Long
)

@Entity(tableName = "pinned_chats")
data class PinnedChatEntity(
    @PrimaryKey val chatId: Long,
    val title: String,
    val pinnedAt: Long
)

@Entity(tableName = "poster_cache")
data class PosterCacheEntity(
    @PrimaryKey val cacheKey: String,
    val posterUrl: String?,
    val matchedTitle: String?,
    val matchedYear: Int?,
    val fetchedAt: Long
)
