package app.lekker.rebuy

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Two times could be chance, so a habit needs this many. */
private const val MIN_TRIPS = 3

/** Only the latest trips count, so a habit that changes is soon noticed. */
private const val TRIPS_COUNTED = 8

/** Things bought more often than this are on people's minds anyway. */
private const val MIN_EVERY_DAYS = 3

/** Nobody has bought it for this many times its usual gap, so they've stopped. */
private const val GIVE_UP_AFTER = 3

/** How often something is bought. */
data class Habit(val everyDays: Int, val last: LocalDate) {
    fun daysSince(today: LocalDate): Int = DAYS.between(last, today).toInt()

    /** Due from a little early, so it isn't missed by the shop just before it runs out: a day for weekly things, three for monthly ones. */
    fun isDue(today: LocalDate): Boolean = daysSince(today) in (everyDays - (everyDays / 7).coerceAtMost(3))..(everyDays * GIVE_UP_AFTER)
}

/** The habit in the days something was bought, or null when they're too few or too irregular to tell. */
fun findHabit(boughtOn: Collection<LocalDate>): Habit? {
    val trips = mutableListOf<LocalDate>()
    for (day in boughtOn.distinct().sortedDescending()) {
        // Going back the next day for what was forgotten is still the same shop. The later day stands for both.
        if (trips.isEmpty() || DAYS.between(day, trips.last()) > 1) trips += day
        if (trips.size == TRIPS_COUNTED) break
    }
    if (trips.size < MIN_TRIPS) return null
    val gaps = trips.zipWithNext { later, earlier -> DAYS.between(earlier, later).toDouble() }
    // Medians, so one holiday or one extra pint doesn't throw it.
    val usual = median(gaps)
    val spread = median(gaps.map { abs(it - usual) })
    if (usual < MIN_EVERY_DAYS || spread > max(2.0, usual * 0.35)) return null
    return Habit(usual.roundToInt(), trips.first())
}

private fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}
