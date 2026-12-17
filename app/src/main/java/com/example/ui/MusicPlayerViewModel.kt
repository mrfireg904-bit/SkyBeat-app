package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.AudioLibraryRepository
import com.example.data.AudioTrack
import com.example.data.PlayerPreferencesRepository
import com.example.data.SavedPlaybackState
import com.example.data.SortDirection
import com.example.data.SortField
import com.example.data.SortPreference
import com.example.data.ThemeMode
import com.example.playback.SkyBeatPlaybackService
import com.example.playback.SleepTimerManager
import com.example.playback.SleepTimerState
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MusicPlayerUiState(
    val displayedTracks: List<AudioTrack> = emptyList(),
    val totalTrackCount: Int = 0,
    val sortPreference: SortPreference = SortPreference(),
    val searchQuery: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hasAudioPermission: Boolean = false,
    val isLoadingLibrary: Boolean = false,
    val currentTrack: SavedPlaybackState? = null,
    val isPlaying: Boolean = false,
    val isResumedFromLastSession: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val sleepTimerState: SleepTimerState = SleepTimerState.Off,
)

class MusicPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val libraryRepository = AudioLibraryRepository(application.applicationContext)
    private val preferencesRepository = PlayerPreferencesRepository(application.applicationContext)

    private val allTracksFlow = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val searchQueryFlow = MutableStateFlow("")
    private val permissionFlow = MutableStateFlow(false)
    private val isLoadingFlow = MutableStateFlow(false)

    private val playerSnapshotFlow = MutableStateFlow(PlayerRuntimeState())

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionPollJob: Job? = null
    private var hasRestoredColdSession = false
    private var latestSavedSnapshot: SavedPlaybackState? = null

    private data class PlayerRuntimeState(
        val currentTrack: SavedPlaybackState? = null,
        val isPlaying: Boolean = false,
        val isResumedFromLastSession: Boolean = false,
        val currentPositionMs: Long = 0L,
        val durationMs: Long = 0L,
        val shuffleEnabled: Boolean = false,
        val repeatMode: Int = Player.REPEAT_MODE_OFF,
    )

    val uiState: StateFlow<MusicPlayerUiState> = combine(
        allTracksFlow,
        searchQueryFlow,
        preferencesRepository.sortPreferenceFlow,
        preferencesRepository.themeModeFlow,
        permissionFlow,
        isLoadingFlow,
        playerSnapshotFlow,
        SleepTimerManager.state,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val tracks = values[0] as List<AudioTrack>
        val query = values[1] as String
        val sort = values[2] as SortPreference
        val theme = values[3] as ThemeMode
        val hasPerm = values[4] as Boolean
        val loading = values[5] as Boolean
        val runtime = values[6] as PlayerRuntimeState
        val timerState = values[7] as SleepTimerState

        val sorted = AudioLibraryRepository.sortTracks(tracks, sort)
        val filtered = if (query.isBlank()) {
            sorted
        } else {
            val q = query.trim().lowercase()
            sorted.filter { track ->
                track.title.lowercase().contains(q) ||
                    track.artist.lowercase().contains(q) ||
                    track.album.lowercase().contains(q)
            }
        }

        MusicPlayerUiState(
            displayedTracks = filtered,
            totalTrackCount = tracks.size,
            sortPreference = sort,
            searchQuery = query,
            themeMode = theme,
            hasAudioPermission = hasPerm,
            isLoadingLibrary = loading,
            currentTrack = runtime.currentTrack,
            isPlaying = runtime.isPlaying,
            isResumedFromLastSession = runtime.isResumedFromLastSession,
            currentPositionMs = runtime.currentPositionMs,
            durationMs = runtime.durationMs,
            shuffleEnabled = runtime.shuffleEnabled,
            repeatMode = runtime.repeatMode,
            sleepTimerState = timerState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MusicPlayerUiState()
    )

    init {
        viewModelScope.launch {
            val saved = preferencesRepository.getSavedPlaybackStateOnce()
            latestSavedSnapshot = saved
            if (saved != null && playerSnapshotFlow.value.currentTrack == null) {
                playerSnapshotFlow.update {
                    it.copy(
                        currentTrack = saved,
                        currentPositionMs = saved.positionMs,
                        durationMs = saved.durationMs,
                        isResumedFromLastSession = true,
                    )
                }
            }
            tryRestoreSessionToController()
        }
        connectMediaController()
    }

    fun onPermissionStatusChanged(granted: Boolean) {
        val wasGranted = permissionFlow.value
        permissionFlow.value = granted
        if (granted && (!wasGranted || allTracksFlow.value.isEmpty())) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        if (!permissionFlow.value) return
        viewModelScope.launch {
            isLoadingFlow.value = true
            val loaded = runCatching { libraryRepository.loadAudioTracks() }.getOrDefault(emptyList())
            allTracksFlow.value = loaded
            isLoadingFlow.value = false
            tryRestoreSessionToController()
        }
    }

    fun onSearchQueryChanged(query: String) {
        searchQueryFlow.value = query
    }

    fun onSelectSortField(field: SortField) {
        viewModelScope.launch {
            val current = uiState.value.sortPreference
            val next = if (current.field == field) {
                val toggled = if (current.direction == SortDirection.ASCENDING) {
                    SortDirection.DESCENDING
                } else {
                    SortDirection.ASCENDING
                }
                current.copy(direction = toggled)
            } else {
                val defaultDirection = if (field == SortField.DATE_ADDED) {
                    SortDirection.DESCENDING
                } else {
                    SortDirection.ASCENDING
                }
                SortPreference(field = field, direction = defaultDirection)
            }
            preferencesRepository.setSortPreference(next)
        }
    }

    fun toggleDarkMode(currentlyDark: Boolean) {
        viewModelScope.launch {
            val nextMode = if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK
            preferencesRepository.setThemeMode(nextMode)
        }
    }

    fun playTrack(track: AudioTrack) {
        val tracksToQueue = uiState.value.displayedTracks.ifEmpty { listOf(track) }
        val startIndex = tracksToQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        val mediaItems = tracksToQueue.map { it.toMediaItem() }

        val controller = mediaController
        if (controller != null) {
            hasRestoredColdSession = true
            controller.setMediaItems(mediaItems, startIndex, 0L)
            controller.prepare()
            controller.play()
        }

        val snapshot = track.toSavedPlaybackState(positionMs = 0L)
        latestSavedSnapshot = snapshot
        playerSnapshotFlow.update {
            it.copy(
                currentTrack = snapshot,
                isPlaying = true,
                isResumedFromLastSession = false,
                currentPositionMs = 0L,
                durationMs = track.durationMs,
            )
        }
        viewModelScope.launch {
            preferencesRepository.savePlaybackState(snapshot)
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            val saved = playerSnapshotFlow.value.currentTrack ?: latestSavedSnapshot ?: return
            prepareSavedTrackAndPlay(controller, saved, playImmediately = true)
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            controller.seekTo(clamped)
        }
        playerSnapshotFlow.update { state ->
            state.copy(
                currentPositionMs = clamped,
                currentTrack = state.currentTrack?.copy(positionMs = clamped),
            )
        }
        viewModelScope.launch {
            preferencesRepository.updatePositionOnly(clamped)
        }
    }

    fun skipToNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
            if (!controller.isPlaying) {
                controller.play()
            }
        }
    }

    fun skipToPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3_000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
            if (!controller.isPlaying) {
                controller.play()
            }
        } else {
            controller.seekTo(0L)
        }
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        val next = !controller.shuffleModeEnabled
        controller.shuffleModeEnabled = next
        playerSnapshotFlow.update { it.copy(shuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        val next = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        controller.repeatMode = next
        playerSnapshotFlow.update { it.copy(repeatMode = next) }
    }

    fun startSleepTimerMinutes(minutes: Int) {
        SleepTimerManager.startTimerMinutes(minutes)
    }

    fun startSleepTimerEndOfTrack() {
        SleepTimerManager.setEndOfTrack()
    }

    fun cancelSleepTimer() {
        SleepTimerManager.cancel()
    }

    fun persistCurrentPositionNow() {
        val controller = mediaController
        val activeTrack = playerSnapshotFlow.value.currentTrack ?: return
        val position = if (controller != null && controller.mediaItemCount > 0) {
            controller.currentPosition.coerceAtLeast(0L)
        } else {
            playerSnapshotFlow.value.currentPositionMs
        }
        val duration = if (controller != null && controller.duration > 0L) {
            controller.duration
        } else {
            activeTrack.durationMs
        }
        val snapshot = activeTrack.copy(
            positionMs = position,
            durationMs = duration
        )
        viewModelScope.launch {
            preferencesRepository.savePlaybackState(snapshot)
        }
    }

    private fun connectMediaController() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, SkyBeatPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { controller ->
                    mediaController = controller
                    attachControllerListener(controller)
                    syncFromLiveController(controller)
                    tryRestoreSessionToController()
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    private fun attachControllerListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncFromLiveController(controller)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncFromLiveController(controller)
                if (isPlaying) {
                    playerSnapshotFlow.update { it.copy(isResumedFromLastSession = false) }
                    startPositionPoll(controller)
                } else {
                    stopPositionPoll()
                    persistCurrentPositionNow()
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                playerSnapshotFlow.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                playerSnapshotFlow.update { it.copy(repeatMode = repeatMode) }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                playerSnapshotFlow.update {
                    it.copy(currentPositionMs = controller.currentPosition.coerceAtLeast(0L))
                }
            }
        })
    }

    private fun syncFromLiveController(controller: MediaController) {
        if (controller.mediaItemCount == 0) return
        val item = controller.currentMediaItem ?: return
        val extras = item.mediaMetadata.extras
        val trackId = extras?.getLong(SkyBeatPlaybackService.EXTRA_TRACK_ID, -1L) ?: -1L
        val uriString = item.localConfiguration?.uri?.toString()
            ?: extras?.getString(SkyBeatPlaybackService.EXTRA_CONTENT_URI)
            ?: ""
        val duration = controller.duration.takeIf { it > 0L }
            ?: extras?.getLong(SkyBeatPlaybackService.EXTRA_DURATION_MS, 0L)
            ?: 0L
        val position = controller.currentPosition.coerceAtLeast(0L)

        val snapshot = SavedPlaybackState(
            trackId = trackId,
            contentUri = uriString,
            title = item.mediaMetadata.title?.toString().orEmpty().ifEmpty { "Unknown" },
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            albumArtUri = item.mediaMetadata.artworkUri?.toString(),
            durationMs = duration,
            positionMs = position,
        )
        playerSnapshotFlow.update {
            it.copy(
                currentTrack = snapshot,
                isPlaying = controller.isPlaying,
                currentPositionMs = position,
                durationMs = duration,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = controller.repeatMode,
            )
        }
        if (controller.isPlaying) {
            startPositionPoll(controller)
        }
    }

    private fun tryRestoreSessionToController() {
        val controller = mediaController ?: return
        if (hasRestoredColdSession) return
        if (controller.mediaItemCount > 0) {
            hasRestoredColdSession = true
            return
        }
        val saved = latestSavedSnapshot ?: return
        hasRestoredColdSession = true
        prepareSavedTrackAndPlay(controller, saved, playImmediately = false)
    }

    private fun prepareSavedTrackAndPlay(
        controller: MediaController,
        saved: SavedPlaybackState,
        playImmediately: Boolean,
    ) {
        val libraryTracks = AudioLibraryRepository.sortTracks(
            allTracksFlow.value,
            uiState.value.sortPreference
        )
        val matchedIndex = libraryTracks.indexOfFirst {
            it.id == saved.trackId || it.contentUri.toString() == saved.contentUri
        }
        if (matchedIndex >= 0) {
            val items = libraryTracks.map { it.toMediaItem() }
            controller.setMediaItems(items, matchedIndex, saved.positionMs)
        } else {
            controller.setMediaItems(listOf(saved.toMediaItem()), 0, saved.positionMs)
        }
        controller.prepare()
        if (playImmediately) {
            controller.play()
        } else {
            controller.pause()
        }
        playerSnapshotFlow.update {
            it.copy(
                currentTrack = saved,
                currentPositionMs = saved.positionMs,
                durationMs = saved.durationMs,
                isPlaying = playImmediately,
                isResumedFromLastSession = !playImmediately,
            )
        }
    }

    private fun startPositionPoll(controller: MediaController) {
        positionPollJob?.cancel()
        positionPollJob = viewModelScope.launch {
            while (isActive && controller.isPlaying) {
                val pos = controller.currentPosition.coerceAtLeast(0L)
                val dur = controller.duration.takeIf { it > 0L } ?: playerSnapshotFlow.value.durationMs
                playerSnapshotFlow.update {
                    it.copy(currentPositionMs = pos, durationMs = dur)
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionPoll() {
        positionPollJob?.cancel()
        positionPollJob = null
    }

    override fun onCleared() {
        stopPositionPoll()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onCleared()
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putLong(SkyBeatPlaybackService.EXTRA_TRACK_ID, id)
            putString(SkyBeatPlaybackService.EXTRA_CONTENT_URI, contentUri.toString())
            putLong(SkyBeatPlaybackService.EXTRA_DURATION_MS, durationMs)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifEmpty { null })
            .setAlbumTitle(album.ifEmpty { null })
            .setArtworkUri(albumArtUri)
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(contentUri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun SavedPlaybackState.toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putLong(SkyBeatPlaybackService.EXTRA_TRACK_ID, trackId)
            putString(SkyBeatPlaybackService.EXTRA_CONTENT_URI, contentUri)
            putLong(SkyBeatPlaybackService.EXTRA_DURATION_MS, durationMs)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifEmpty { null })
            .setAlbumTitle(album.ifEmpty { null })
            .setArtworkUri(albumArtUri?.let(Uri::parse))
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(trackId.toString())
            .setUri(contentUri.toUri())
            .setMediaMetadata(metadata)
            .build()
    }

    private fun AudioTrack.toSavedPlaybackState(positionMs: Long): SavedPlaybackState {
        return SavedPlaybackState(
            trackId = id,
            contentUri = contentUri.toString(),
            title = title,
            artist = artist,
            album = album,
            albumArtUri = albumArtUri?.toString(),
            durationMs = durationMs,
            positionMs = positionMs,
        )
    }
}
