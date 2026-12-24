package app.lekker.client.timers.domain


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
