package app.lekker.client.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate

class DatesTest {
    private val today = LocalDate(2026, 12, 22)

    @Test
    fun namesDaysNearToday() {
        assertEquals(listOf("Yesterday", "Today", "Tomorrow", "Thursday"), (-1..2).map { dayLabel(today + it, today) })
        assertEquals("1 Jan", shortDate(today + 10))
    }

    @Test
    fun saysHowLongAgo() {
        val expected = mapOf(0 to "today", 1 to "yesterday", 5 to "5 days ago", 21 to "3 weeks ago", 122 to "4 months ago", 800 to "2 years ago")
        assertEquals(expected.values.toList(), expected.keys.map { ago(today + -it, today) })
    }

    @Test
    fun readsDatesAndMoments() {
        assertEquals(today, dayOf("2026-12-22"))
        assertEquals(today, dayOf("2026-12-22T12:00:00.123Z"))
    }

    @Test
    fun formatsMinutes() {
        assertEquals(listOf("", "45 min", "1 h", "1 h 20 min"), listOf(null, 45, 60, 80).map(::formatMinutes))
    }
}
