package com.example.data

import android.net.Uri
import java.util.Locale

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val dateAddedSec: Long,
    val contentUri: Uri,
    val albumArtUri: Uri?,
)

enum class SortField {
    NAME,
    DURATION,
    DATE_ADDED,
}

enum class SortDirection {
    ASCENDING,
    DESCENDING,
}

data class SortPreference(
    val field: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASCENDING,
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class SavedPlaybackState(
    val trackId: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtUri: String?,
    val durationMs: Long,
    val positionMs: Long,
)

fun formatDuration(durationMs: Long): String {
    val safeMs = durationMs.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
