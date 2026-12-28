package com.example.handstandtimer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class HandstandViewModel(app: Application) : AndroidViewModel(app) {

    private val store = IntervalStore(File(app.filesDir, "intervals.csv"))
    private val tracker = HandstandTracker(onFinished = store::add)

    val intervals: StateFlow<List<Interval>> = store.intervals
    val active: StateFlow<ActiveHandstand?> = tracker.active

    fun onFrame(timeMs: Long, isHandstand: Boolean) = tracker.onFrame(timeMs, isHandstand)

    fun onCameraStopped() = tracker.stop()
}
