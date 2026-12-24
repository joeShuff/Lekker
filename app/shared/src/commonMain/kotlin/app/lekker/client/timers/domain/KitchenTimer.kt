package app.lekker.client.timers.domain

import kotlin.time.Clock
import kotlinx.serialization.Serializable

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

fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** "4:05" or "1:04:05". Rounded up, so it reaches 0:00 only when the time is up. */
fun clock(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = (total % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}
