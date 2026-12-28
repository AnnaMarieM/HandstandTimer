package com.example.handstandtimer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Stores intervals as plain text, one "startMs,endMs" line each. No video is ever stored. */
class IntervalStore(private val file: File) {

    private val _intervals = MutableStateFlow(load())
    val intervals: StateFlow<List<Interval>> = _intervals

    @Synchronized
    fun add(interval: Interval) {
        file.appendText("${interval.start},${interval.end}\n")
        _intervals.value = _intervals.value + interval
    }

    private fun load(): List<Interval> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { line ->
            val parts = line.split(',')
            val s = parts.getOrNull(0)?.toLongOrNull()
            val e = parts.getOrNull(1)?.toLongOrNull()
            if (s != null && e != null) Interval(s, e) else null
        }
    }
}
