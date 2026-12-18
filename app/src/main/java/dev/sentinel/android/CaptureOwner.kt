package dev.sentinel.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job

/** Main-thread owner. Cancellation is only a request, AudioRecord is released on completion. */
internal class CaptureOwner {
    var current by mutableStateOf<Job?>(null)
        private set

    fun claim(job: Job): Boolean {
        if (current != null) return false
        current = job
        return true
    }

    fun stop() { current?.cancel() }

    fun release(job: Job) {
        if (current === job) current = null
    }
}
