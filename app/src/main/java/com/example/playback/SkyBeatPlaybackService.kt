package com.example.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.R
import com.example.data.PlayerPreferencesRepository
import com.example.data.SavedPlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
class SkyBeatPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var preferencesRepository: PlayerPreferencesRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var positionTickerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = PlayerPreferencesRepository(applicationContext)
        createNotificationChannelIfNeeded()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    if (SleepTimerManager.onTrackEndedForSleepTimer()) {
                        player.pause()
                    }
                }
                persistCurrentSnapshot(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    startPositionTicker(player)
                } else {
                    stopPositionTicker()
                    persistCurrentSnapshot(player)
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                persistCurrentSnapshot(player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    SleepTimerManager.onTrackEndedForSleepTimer()
                    persistCurrentSnapshot(player)
                }
            }
        })

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()

        SleepTimerManager.setOnExpiredListener {
            val activePlayer = mediaSession?.player ?: return@setOnExpiredListener
            activePlayer.pause()
            persistCurrentSnapshot(activePlayer)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player != null) {
            flushSnapshotBlocking(player)
            player.pause()
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        SleepTimerManager.setOnExpiredListener(null)
        stopPositionTicker()
        mediaSession?.run {
            flushSnapshotBlocking(player)
            player.release()
            release()
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startPositionTicker(player: Player) {
        positionTickerJob?.cancel()
        positionTickerJob = serviceScope.launch {
            while (isActive && player.isPlaying) {
                persistCurrentSnapshot(player)
                delay(1500L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun buildSnapshot(player: Player): SavedPlaybackState? {
        val item = player.currentMediaItem ?: return null
        val extras = item.mediaMetadata.extras
        val trackId = extras?.getLong(EXTRA_TRACK_ID, -1L) ?: -1L
        val uriString = item.localConfiguration?.uri?.toString()
            ?: extras?.getString(EXTRA_CONTENT_URI)
            ?: return null
        val duration = player.duration.takeIf { it > 0L }
            ?: extras?.getLong(EXTRA_DURATION_MS, 0L)
            ?: 0L
        val position = player.currentPosition.coerceIn(0L, duration.coerceAtLeast(player.currentPosition))

        return SavedPlaybackState(
            trackId = trackId,
            contentUri = uriString,
            title = item.mediaMetadata.title?.toString().orEmpty().ifEmpty { "Unknown" },
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            albumArtUri = item.mediaMetadata.artworkUri?.toString(),
            durationMs = duration,
            positionMs = position,
        )
    }

    private fun persistCurrentSnapshot(player: Player) {
        val snapshot = buildSnapshot(player) ?: return
        serviceScope.launch(Dispatchers.IO) {
            preferencesRepository.savePlaybackState(snapshot)
        }
    }

    private fun flushSnapshotBlocking(player: Player) {
        val snapshot = buildSnapshot(player) ?: return
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(600L) {
                preferencesRepository.savePlaybackState(snapshot)
            }
        }
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.playback_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.playback_notification_channel_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "skybeat_playback_channel"
        const val EXTRA_TRACK_ID = "extra_track_id"
        const val EXTRA_CONTENT_URI = "extra_content_uri"
        const val EXTRA_DURATION_MS = "extra_duration_ms"
    }
}
