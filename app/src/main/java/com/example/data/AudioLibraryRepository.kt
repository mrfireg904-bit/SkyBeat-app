package com.example.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AudioLibraryRepository(private val context: Context) {

    suspend fun loadAudioTracks(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<AudioTrack>()
        val resolver: ContentResolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
        )

        val selection = "${MediaStore.Audio.Media.DURATION} > 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        resolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val displayCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val rawTitle = cursor.getString(titleCol)?.trim().orEmpty()
                val rawDisplay = cursor.getString(displayCol)?.substringBeforeLast('.')?.trim().orEmpty()
                val title = rawTitle.ifEmpty { rawDisplay.ifEmpty { "Audio #$id" } }

                val rawArtist = cursor.getString(artistCol)?.trim().orEmpty()
                val artist = if (rawArtist.isEmpty() || rawArtist == "<unknown>") {
                    ""
                } else {
                    rawArtist
                }

                val rawAlbum = cursor.getString(albumCol)?.trim().orEmpty()
                val album = if (rawAlbum.isEmpty() || rawAlbum == "<unknown>") "" else rawAlbum

                val albumId = cursor.getLong(albumIdCol)
                val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                val dateAddedSec = cursor.getLong(dateAddedCol).coerceAtLeast(0L)

                val contentUri = ContentUris.withAppendedId(collection, id)
                val albumArtUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    )
                } else {
                    null
                }

                tracks += AudioTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    dateAddedSec = dateAddedSec,
                    contentUri = contentUri,
                    albumArtUri = albumArtUri,
                )
            }
        }
        tracks
    }

    companion object {
        fun sortTracks(
            tracks: List<AudioTrack>,
            preference: SortPreference,
        ): List<AudioTrack> {
            val comparator: Comparator<AudioTrack> = when (preference.field) {
                SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                SortField.DURATION -> compareBy<AudioTrack> { it.durationMs }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                SortField.DATE_ADDED -> compareBy<AudioTrack> { it.dateAddedSec }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            }
            return when (preference.direction) {
                SortDirection.ASCENDING -> tracks.sortedWith(comparator)
                SortDirection.DESCENDING -> tracks.sortedWith(comparator.reversed())
            }
        }
    }
}
