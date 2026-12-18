package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TeleStreamDao {
    @Query("SELECT * FROM watch_history ORDER BY lastWatchedAt DESC LIMIT 30")
    fun observeWatchHistory(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT positionMs FROM watch_history WHERE stableKey = :stableKey LIMIT 1")
    suspend fun getResumePosition(stableKey: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchHistory(entry: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE stableKey = :stableKey")
    suspend fun deleteHistoryItem(stableKey: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearWatchHistory()

    @Query("SELECT * FROM pinned_chats ORDER BY pinnedAt DESC")
    fun observePinnedChats(): Flow<List<PinnedChatEntity>>

    @Query("SELECT chatId FROM pinned_chats")
    suspend fun getPinnedChatIds(): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM pinned_chats WHERE chatId = :chatId)")
    suspend fun isPinned(chatId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pinChat(chat: PinnedChatEntity)

    @Query("DELETE FROM pinned_chats WHERE chatId = :chatId")
    suspend fun unpinChat(chatId: Long)

    @Query("DELETE FROM pinned_chats")
    suspend fun clearPinnedChats()

    @Query("SELECT * FROM poster_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getPosterCache(cacheKey: String): PosterCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPosterCache(entry: PosterCacheEntity)
}
