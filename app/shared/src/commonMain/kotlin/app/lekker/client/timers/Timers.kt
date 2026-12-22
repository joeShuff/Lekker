package app.lekker.client.timers

import app.lekker.client.data.lekkerJson
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** A running timer stores when it ends rather than counting down, so it stays right while the app is closed. */
@Serializable
data class KitchenTimer(
    val id: Int,
    val recipeId: Long,
    val recipeName: String,
    /** Step number, from 1. */
    val step: Int,
    /** The start of the step's text. */
    val text: String,
    /** What it was set for. */
    val seconds: Int,
    /** When it ends, in milliseconds since 1970. Null while paused. */
    val endsAt: Long? = null,
    /** Milliseconds left while paused. */
    val left: Long = 0,
) {
    fun msLeft(now: Long): Long = if (endsAt == null) left else (endsAt - now).coerceAtLeast(0)

    fun isFinished(now: Long): Boolean = endsAt != null && endsAt <= now
}

/** Has the phone ring when a timer ends, even if Lekker has been closed since. */
interface Alarms {
    /** Rings when the timer ends. Setting one again moves it, and stops it if it was ringing. */
    fun set(timer: KitchenTimer)

    /** Forgets the timer, and stops it if it was ringing. */
    fun cancel(id: Int)
}

/** For the desktop build and tests. */
object NoAlarms : Alarms {
    override fun set(timer: KitchenTimer) = Unit
    override fun cancel(id: Int) = Unit
}

fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** Kitchen timers, kept on this phone. */
class Timers(private val settings: Settings, private val alarms: Alarms, private val now: () -> Long = ::nowMs) {
    private val _all = MutableStateFlow(stored())
    val all: StateFlow<List<KitchenTimer>> = _all.asStateFlow()

    fun start(recipeId: Long, recipeName: String, step: Int, text: String, seconds: Int) {
        val id = (all.value.maxOfOrNull { it.id } ?: 0) + 1
        val timer = KitchenTimer(id, recipeId, recipeName, step, text, seconds, endsAt = now() + seconds * 1000L)
        save(all.value + timer)
        alarms.set(timer)
    }

    fun pause(id: Int) = change(id) { it.copy(left = it.msLeft(now()), endsAt = null) }

    fun resume(id: Int) = change(id) { it.copy(endsAt = now() + it.left) }

    /** Adds a minute. A finished timer starts again with one minute. */
    fun addMinute(id: Int) = change(id) {
        if (it.endsAt == null) it.copy(left = it.left + MINUTE) else it.copy(endsAt = maxOf(it.endsAt, now()) + MINUTE)
    }

    fun remove(id: Int) {
        save(all.value.filter { it.id != id })
        alarms.cancel(id)
    }

    fun clear() = all.value.forEach { remove(it.id) }

    /** Sets the phone's alarms again. It forgets them when it restarts, and may only now be allowed to ring on time. */
    fun renewAlarms() = all.value.filter { it.endsAt != null && !it.isFinished(now()) }.forEach(alarms::set)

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

/** "4:05" or "1:04:05". Rounded up, so it reaches 0:00 only when the time is up. */
fun clock(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = (total % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}
