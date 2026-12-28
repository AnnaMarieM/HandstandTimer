package com.example.handstandtimer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A finished handstand, in epoch milliseconds. */
data class Interval(val start: Long, val end: Long) {
    val durationMs: Long get() = end - start
}

/** A handstand that is happening right now. */
data class ActiveHandstand(val start: Long)

/**
 * Turns noisy per-frame "is this a handstand?" flags into clean intervals.
 *
 *  - A handstand starts only after the pose has been seen for [START_CONFIRM_MS].
 *  - It ends only after the pose has been missing for [END_GRACE_MS]
 *    (the interval then ends at the last frame where the pose was seen).
 *  - Intervals shorter than [MIN_DURATION_MS] are discarded.
 */
class HandstandTracker(
    private val onFinished: (Interval) -> Unit,
    /** Called with true when a handstand is confirmed, false when it ends. */
    private val onEvent: (entered: Boolean) -> Unit = {},
) {

    private enum class State { IDLE, CANDIDATE, ACTIVE }

    private var state = State.IDLE
    private var startMs = 0L
    private var lastPositiveMs = 0L

    private val _active = MutableStateFlow<ActiveHandstand?>(null)
    val active: StateFlow<ActiveHandstand?> = _active

    @Synchronized
    fun onFrame(timeMs: Long, isHandstand: Boolean) {
        when (state) {
            State.IDLE -> if (isHandstand) {
                state = State.CANDIDATE
                startMs = timeMs
                lastPositiveMs = timeMs
            }

            State.CANDIDATE -> if (isHandstand) {
                lastPositiveMs = timeMs
                if (timeMs - startMs >= START_CONFIRM_MS) {
                    state = State.ACTIVE
                    _active.value = ActiveHandstand(startMs)
                    onEvent(true)
                }
            } else if (timeMs - lastPositiveMs > CANDIDATE_GAP_MS) {
                state = State.IDLE
            }

            State.ACTIVE -> if (isHandstand) {
                lastPositiveMs = timeMs
            } else if (timeMs - lastPositiveMs >= END_GRACE_MS) {
                finish(announce = true)
            }
        }
    }

    /** Call when the camera stops (app paused) so a running handstand is not lost. */
    @Synchronized
    fun stop() {
        if (state == State.ACTIVE) finish(announce = false)
        state = State.IDLE
    }

    private fun finish(announce: Boolean) {
        val interval = Interval(startMs, lastPositiveMs)
        state = State.IDLE
        _active.value = null
        if (announce) onEvent(false)
        if (interval.durationMs >= MIN_DURATION_MS) onFinished(interval)
    }

    companion object {
        const val START_CONFIRM_MS = 600L
        const val CANDIDATE_GAP_MS = 400L
        const val END_GRACE_MS = 2000L
        const val MIN_DURATION_MS = 1500L
    }
}
