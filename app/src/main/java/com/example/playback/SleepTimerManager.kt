package com.example.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data class Countdown(val remainingSeconds: Long, val totalSeconds: Long) : SleepTimerState
    data object EndOfTrack : SleepTimerState
}

object SleepTimerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null
    private var onExpiredCallback: (() -> Unit)? = null

    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun setOnExpiredListener(listener: (() -> Unit)?) {
        onExpiredCallback = listener
    }

    fun startTimerMinutes(minutes: Int) {
        val safeSeconds = (minutes.coerceIn(1, 180)) * 60L
        countdownJob?.cancel()
        _state.value = SleepTimerState.Countdown(
            remainingSeconds = safeSeconds,
            totalSeconds = safeSeconds
        )
        countdownJob = scope.launch {
            var remaining = safeSeconds
            while (remaining > 0L) {
                delay(1000L)
                remaining -= 1L
                if (remaining > 0L) {
                    _state.value = SleepTimerState.Countdown(
                        remainingSeconds = remaining,
                        totalSeconds = safeSeconds
                    )
                }
            }
            _state.value = SleepTimerState.Off
            onExpiredCallback?.invoke()
        }
    }

    fun setEndOfTrack() {
        countdownJob?.cancel()
        _state.value = SleepTimerState.EndOfTrack
    }

    fun onTrackEndedForSleepTimer(): Boolean {
        if (_state.value is SleepTimerState.EndOfTrack) {
            _state.value = SleepTimerState.Off
            onExpiredCallback?.invoke()
            return true
        }
        return false
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        _state.value = SleepTimerState.Off
    }
}
