package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "telestream_prefs")

data class PlayerPreferences(
    val seekIncrementSeconds: Int = 10,
    val defaultPlaybackSpeed: Float = 1.0f,
    val autoPlayNext: Boolean = true,
    val showDebugHud: Boolean = true,
    val useTvLayout: Boolean = true,
    val cacheLimitMb: Int = 500
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val SEEK_INCREMENT = intPreferencesKey("seek_increment_seconds")
        val DEFAULT_SPEED = floatPreferencesKey("default_playback_speed")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val SHOW_DEBUG_HUD = booleanPreferencesKey("show_debug_hud")
        val USE_TV_LAYOUT = booleanPreferencesKey("use_tv_layout")
        val CACHE_LIMIT_MB = intPreferencesKey("cache_limit_mb")
    }

    val preferences: Flow<PlayerPreferences> = context.dataStore.data.map { prefs ->
        PlayerPreferences(
            seekIncrementSeconds = prefs[Keys.SEEK_INCREMENT] ?: 10,
            defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
            autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            showDebugHud = prefs[Keys.SHOW_DEBUG_HUD] ?: true,
            useTvLayout = prefs[Keys.USE_TV_LAYOUT] ?: true,
            cacheLimitMb = prefs[Keys.CACHE_LIMIT_MB] ?: 500
        )
    }

    suspend fun setSeekIncrement(seconds: Int) {
        context.dataStore.edit { it[Keys.SEEK_INCREMENT] = seconds }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_SPEED] = speed }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setShowDebugHud(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_DEBUG_HUD] = enabled }
    }

    suspend fun setUseTvLayout(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_TV_LAYOUT] = enabled }
    }

    suspend fun setCacheLimitMb(limitMb: Int) {
        context.dataStore.edit { it[Keys.CACHE_LIMIT_MB] = limitMb.coerceAtLeast(0) }
    }
}
