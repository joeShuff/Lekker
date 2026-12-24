package app.lekker.client.timers.domain

import kotlinx.coroutines.flow.StateFlow

/** Kitchen timers, kept on this phone. */
interface Timers {
    val all: StateFlow<List<KitchenTimer>>

    fun start(recipeId: Long, recipeName: String, step: Int, text: String, seconds: Int)

    fun pause(id: Int)

    fun resume(id: Int)

    /** Adds a minute. A finished timer starts again with one minute. */
    fun addMinute(id: Int)

    fun remove(id: Int)

    fun clear()

    /** Sets the phone's alarms again. It forgets them when it restarts, and may only now be allowed to ring on time. */
    fun renewAlarms()
}
