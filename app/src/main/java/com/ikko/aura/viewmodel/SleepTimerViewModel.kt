package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ikko.aura.player.SleepTimer
import com.ikko.aura.player.sleep.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Lightweight live sleep-timer status for the NowPlaying 3-dots menu. */
@HiltViewModel
class SleepTimerViewModel @Inject constructor(
    private val sleepTimer: SleepTimer,
) : ViewModel() {

    sealed interface Status {
        data object Off : Status
        data object EndOfTrack : Status
        data class Minutes(val left: Int) : Status
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val status: StateFlow<Status> = sleepTimer.state.transformLatest { state ->
        when (state) {
            SleepTimerState.Idle -> emit(Status.Off)
            is SleepTimerState.FinishingTrack -> emit(Status.EndOfTrack)
            is SleepTimerState.Counting -> {
                while (true) {
                    val left = sleepTimer.remainingMs()?.let { ((it + 59_999L) / 60_000L).toInt().coerceAtLeast(1) }
                    if (left == null) {
                        emit(Status.Off)
                        break
                    }
                    emit(Status.Minutes(left))
                    delay(15_000L)
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Status.Off)

    fun startMinutes(minutes: Int) {
        sleepTimer.start(minutes * 60_000L, finishCurrentTrack = true)
    }

    fun startEndOfTrack() {
        sleepTimer.start(1L, finishCurrentTrack = true)
    }

    fun cancel() {
        sleepTimer.cancel()
    }
}
