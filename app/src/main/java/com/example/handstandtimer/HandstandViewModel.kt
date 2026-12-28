package com.example.handstandtimer

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class HandstandViewModel(app: Application) : AndroidViewModel(app) {

    private val store = IntervalStore(File(app.filesDir, "intervals.csv"))

    // Rising two-tone "ack" when a handstand is confirmed, low "nack" buzz when it ends.
    private val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
    private val tracker = HandstandTracker(
        onFinished = store::add,
        onEvent = { entered ->
            tone.startTone(if (entered) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK)
        }
    )

    val intervals: StateFlow<List<Interval>> = store.intervals
    val active: StateFlow<ActiveHandstand?> = tracker.active

    /** Raw per-frame detection (before smoothing), for the on-screen indicator. */
    private val _detecting = MutableStateFlow(false)
    val detecting: StateFlow<Boolean> = _detecting

    /** Latest detected skeleton(s), for the debug overlay. */
    private val _skeleton = MutableStateFlow<SkeletonFrame?>(null)
    val skeleton: StateFlow<SkeletonFrame?> = _skeleton

    fun onFrame(timeMs: Long, isHandstand: Boolean, skeleton: SkeletonFrame) {
        _detecting.value = isHandstand
        _skeleton.value = skeleton
        tracker.onFrame(timeMs, isHandstand)
    }

    fun onCameraStopped() {
        _detecting.value = false
        _skeleton.value = null
        tracker.stop()
    }

    override fun onCleared() {
        tone.release()
    }
}
