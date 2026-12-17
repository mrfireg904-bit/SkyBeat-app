package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

private val Context.skyBeatDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "skybeat_preferences"
)

class PlayerPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_DIRECTION = stringPreferencesKey("sort_direction")
        val LAST_TRACK_ID = longPreferencesKey("last_track_id")
        val LAST_TRACK_URI = stringPreferencesKey("last_track_uri")
        val LAST_TRACK_TITLE = stringPreferencesKey("last_track_title")
        val LAST_TRACK_ARTIST = stringPreferencesKey("last_track_artist")
        val LAST_TRACK_ALBUM = stringPreferencesKey("last_track_album")
        val LAST_TRACK_ALBUM_ART_URI = stringPreferencesKey("last_track_album_art_uri")
        val LAST_TRACK_DURATION_MS = longPreferencesKey("last_track_duration_ms")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
    }

    val themeModeFlow: Flow<ThemeMode> = context.skyBeatDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE]
        runCatching { if (raw != null) ThemeMode.valueOf(raw) else ThemeMode.SYSTEM }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    val sortPreferenceFlow: Flow<SortPreference> = context.skyBeatDataStore.data.map { prefs ->
        val field = prefs[Keys.SORT_FIELD]?.let {
            runCatching { SortField.valueOf(it) }.getOrNull()
        } ?: SortField.NAME
        val direction = prefs[Keys.SORT_DIRECTION]?.let {
            runCatching { SortDirection.valueOf(it) }.getOrNull()
        } ?: SortDirection.ASCENDING
        SortPreference(field = field, direction = direction)
    }

    val savedPlaybackFlow: Flow<SavedPlaybackState?> = context.skyBeatDataStore.data.map { prefs ->
        extractPlaybackState(prefs)
    }

    suspend fun getSavedPlaybackStateOnce(): SavedPlaybackState? {
        return context.skyBeatDataStore.data.map { extractPlaybackState(it) }.firstOrNull()
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.skyBeatDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setSortPreference(preference: SortPreference) {
        context.skyBeatDataStore.edit { prefs ->
            prefs[Keys.SORT_FIELD] = preference.field.name
            prefs[Keys.SORT_DIRECTION] = preference.direction.name
        }
    }

    suspend fun savePlaybackState(state: SavedPlaybackState) {
        context.skyBeatDataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = state.trackId
            prefs[Keys.LAST_TRACK_URI] = state.contentUri
            prefs[Keys.LAST_TRACK_TITLE] = state.title
            prefs[Keys.LAST_TRACK_ARTIST] = state.artist
            prefs[Keys.LAST_TRACK_ALBUM] = state.album
            if (state.albumArtUri != null) {
                prefs[Keys.LAST_TRACK_ALBUM_ART_URI] = state.albumArtUri
            } else {
                prefs.remove(Keys.LAST_TRACK_ALBUM_ART_URI)
            }
            prefs[Keys.LAST_TRACK_DURATION_MS] = state.durationMs.coerceAtLeast(0L)
            prefs[Keys.LAST_POSITION_MS] = state.positionMs.coerceAtLeast(0L)
        }
    }

    suspend fun updatePositionOnly(positionMs: Long) {
        context.skyBeatDataStore.edit { prefs ->
            if (prefs.contains(Keys.LAST_TRACK_URI)) {
                prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
            }
        }
    }

    private fun extractPlaybackState(prefs: Preferences): SavedPlaybackState? {
        val uri = prefs[Keys.LAST_TRACK_URI] ?: return null
        val trackId = prefs[Keys.LAST_TRACK_ID] ?: return null
        val title = prefs[Keys.LAST_TRACK_TITLE] ?: return null
        return SavedPlaybackState(
            trackId = trackId,
            contentUri = uri,
            title = title,
            artist = prefs[Keys.LAST_TRACK_ARTIST].orEmpty(),
            album = prefs[Keys.LAST_TRACK_ALBUM].orEmpty(),
            albumArtUri = prefs[Keys.LAST_TRACK_ALBUM_ART_URI],
            durationMs = prefs[Keys.LAST_TRACK_DURATION_MS] ?: 0L,
            positionMs = prefs[Keys.LAST_POSITION_MS] ?: 0L,
        )
    }
}
