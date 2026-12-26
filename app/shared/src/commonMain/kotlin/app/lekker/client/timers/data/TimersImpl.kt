package app.lekker.client.timers.data

import app.lekker.client.data.lekkerJson
import app.lekker.client.timers.domain.Alarms
import app.lekker.client.timers.domain.KitchenTimer
import app.lekker.client.timers.domain.Timers
import app.lekker.client.timers.domain.nowMs
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException

/** Kept in the phone's settings. */
class TimersImpl(private val settings: Settings, private val alarms: Alarms, private val now: () -> Long = ::nowMs) : Timers {
    private val _all = MutableStateFlow(stored())
    override val all: StateFlow<List<KitchenTimer>> = _all.asStateFlow()

    override fun start(recipeId: Long, recipeName: String, step: Int, text: String, seconds: Int) {
        val id = (all.value.maxOfOrNull { it.id } ?: 0) + 1
        val timer = KitchenTimer(id, recipeId, recipeName, step, text, seconds, endsAt = now() + seconds * 1000L)
        save(all.value + timer)
        alarms.set(timer)
    }

    override fun pause(id: Int): Unit = change(id) { it.copy(left = it.msLeft(now()), endsAt = null) }

    override fun resume(id: Int): Unit = change(id) { it.copy(endsAt = now() + it.left) }

    override fun addMinute(id: Int): Unit = change(id) {
        if (it.endsAt == null) it.copy(left = it.left + MINUTE) else it.copy(endsAt = maxOf(it.endsAt, now()) + MINUTE)
    }

    override fun remove(id: Int) {
        save(all.value.filter { it.id != id })
        alarms.cancel(id)
    }

    override fun clear(): Unit = all.value.forEach { remove(it.id) }

    override fun renewAlarms(): Unit = all.value.filter { it.endsAt != null && !it.isFinished(now()) }.forEach(alarms::set)

    private fun change(id: Int, edit: (KitchenTimer) -> KitchenTimer) {
        val timer = edit(all.value.find { it.id == id } ?: return)
        save(all.value.map { if (it.id == id) timer else it })
        if (timer.endsAt == null) alarms.cancel(id) else alarms.set(timer)
    }

    private fun save(timers: List<KitchenTimer>) {
        _all.value = timers
        settings[KEY] = lekkerJson.encodeToString(timers)
    }

    private fun stored(): List<KitchenTimer> = try {
        settings.getStringOrNull(KEY)?.let { lekkerJson.decodeFromString(it) } ?: emptyList()
    } catch (_: SerializationException) {
        emptyList() // Saved by a version of the app with a different shape.
    }

    private companion object {
        const val KEY = "timers"
        const val MINUTE = 60_000L
    }
}
