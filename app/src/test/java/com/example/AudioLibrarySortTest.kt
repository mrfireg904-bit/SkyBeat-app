package com.example

import android.net.Uri
import com.example.data.AudioLibraryRepository
import com.example.data.AudioTrack
import com.example.data.SortDirection
import com.example.data.SortField
import com.example.data.SortPreference
import com.example.data.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AudioLibrarySortTest {

    private val sampleTracks = listOf(
        AudioTrack(
            id = 1L,
            title = "Zebra Song",
            artist = "Artist B",
            album = "Album 1",
            durationMs = 120_000L,
            dateAddedSec = 100L,
            contentUri = Uri.parse("content://media/external/audio/media/1"),
            albumArtUri = null,
        ),
        AudioTrack(
            id = 2L,
            title = "Alpha Beat",
            artist = "Artist A",
            album = "Album 2",
            durationMs = 305_000L,
            dateAddedSec = 300L,
            contentUri = Uri.parse("content://media/external/audio/media/2"),
            albumArtUri = null,
        ),
        AudioTrack(
            id = 3L,
            title = "Midnight Rain",
            artist = "Artist C",
            album = "Album 3",
            durationMs = 45_000L,
            dateAddedSec = 200L,
            contentUri = Uri.parse("content://media/external/audio/media/3"),
            albumArtUri = null,
        ),
    )

    @Test
    fun sortByNameAscendingAndDescending() {
        val asc = AudioLibraryRepository.sortTracks(
            sampleTracks,
            SortPreference(SortField.NAME, SortDirection.ASCENDING)
        )
        assertEquals(listOf("Alpha Beat", "Midnight Rain", "Zebra Song"), asc.map { it.title })

        val desc = AudioLibraryRepository.sortTracks(
            sampleTracks,
            SortPreference(SortField.NAME, SortDirection.DESCENDING)
        )
        assertEquals(listOf("Zebra Song", "Midnight Rain", "Alpha Beat"), desc.map { it.title })
    }

    @Test
    fun sortByDurationAndDateAdded() {
        val byDurationAsc = AudioLibraryRepository.sortTracks(
            sampleTracks,
            SortPreference(SortField.DURATION, SortDirection.ASCENDING)
        )
        assertEquals(listOf(3L, 1L, 2L), byDurationAsc.map { it.id })

        val byDateDesc = AudioLibraryRepository.sortTracks(
            sampleTracks,
            SortPreference(SortField.DATE_ADDED, SortDirection.DESCENDING)
        )
        assertEquals(listOf(2L, 3L, 1L), byDateDesc.map { it.id })
    }

    @Test
    fun formatDurationFormatsMinutesAndHours() {
        assertEquals("00:45", formatDuration(45_000L))
        assertEquals("05:05", formatDuration(305_000L))
        assertEquals("1:01:05", formatDuration(3_665_000L))
    }
}
