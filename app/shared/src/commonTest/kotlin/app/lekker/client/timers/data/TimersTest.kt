package app.lekker.client.timers.data

import app.lekker.client.timers.domain.Alarms
import app.lekker.client.timers.domain.KitchenTimer
import app.lekker.client.timers.domain.clock
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val MIN = 60_000L

class TimersTest {
    private var now = 0L
    private val settings = MapSettings()

    /** When the phone will ring, by timer. */
    private val alarms = mutableMapOf<Int, Long>()

    /** Reads what was saved, as opening the app does. */
    private fun open() = TimersImpl(
        settings,
        object : Alarms {
            override fun set(timer: KitchenTimer) {
                alarms[timer.id] = timer.endsAt!!
            }

            override fun cancel(id: Int) {
                alarms -= id
            }
        },
        now = { now },
    )

    private val timers = open().apply { start(1, "Pasta", 2, "Boil the pasta", 600) }
    private val timer get() = timers.all.value.single()

    @Test
    fun keepsRunningWhileTheAppIsClosed() {
        now = 4 * MIN
        assertEquals(6 * MIN, open().all.value.single().msLeft(now))
        assertEquals(mapOf(1 to 10 * MIN), alarms)
    }

    @Test
    fun standsStillWhilePaused() {
        now = 3 * MIN
        timers.pause(1)
        assertTrue(alarms.isEmpty())
        now = 60 * MIN
        assertEquals(7 * MIN, timer.msLeft(now))
        timers.addMinute(1)
        timers.resume(1)
        assertEquals(68 * MIN, timer.endsAt)
        assertEquals(mapOf(1 to 68 * MIN), alarms)
    }

    @Test
    fun startsAFinishedTimerAgainWithOneMoreMinute() {
        now = 12 * MIN
        assertTrue(timer.isFinished(now))
        timers.addMinute(1)
        assertEquals(MIN, timer.msLeft(now))
        assertEquals(mapOf(1 to 13 * MIN), alarms)
    }

    @Test
    fun setsAlarmsAgainOnlyForRunningTimers() {
        timers.start(1, "Pasta", 3, "Rest", 1200)
        timers.start(1, "Pasta", 4, "Cool", 1200)
        timers.pause(3)
        alarms.clear()
        now = 11 * MIN
        timers.renewAlarms()
        assertEquals(mapOf(2 to 20 * MIN), alarms)
    }

    @Test
    fun forgetsRemovedTimers() {
        timers.start(1, "Pasta", 3, "Rest", 1200)
        timers.clear()
        assertTrue(alarms.isEmpty())
        assertEquals(emptyList(), open().all.value)
    }

    @Test
    fun ignoresBrokenStorage() {
        settings.putString("timers", "{oops")
        assertEquals(emptyList(), open().all.value)
    }

    @Test
    fun showsTheTimeLeft() {
        assertEquals("4:05", clock(245_000))
        assertEquals("1:04:05", clock(3_845_000))
        assertEquals("0:01", clock(1))
    }
}
