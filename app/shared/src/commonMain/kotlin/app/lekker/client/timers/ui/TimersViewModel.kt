package app.lekker.client.timers.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.timers.domain.KitchenTimer
import app.lekker.client.timers.domain.Timers
import app.lekker.client.timers.domain.nowMs
import kotlinx.coroutines.delay

/** The running timers, and how long they have left. */
class TimersViewModel(private val timers: Timers) : ViewModel() {
    val all = timers.all
    var now by mutableLongStateOf(nowMs())
        private set

    /** Counts down until cancelled. */
    suspend fun keepTime() {
        while (true) {
            now = nowMs()
            delay(250)
        }
    }

    fun addMinute(timer: KitchenTimer) = timers.addMinute(timer.id)

    fun pauseOrResume(timer: KitchenTimer) = if (timer.endsAt == null) timers.resume(timer.id) else timers.pause(timer.id)

    fun remove(timer: KitchenTimer) = timers.remove(timer.id)

    fun renewAlarms() = timers.renewAlarms()
}
