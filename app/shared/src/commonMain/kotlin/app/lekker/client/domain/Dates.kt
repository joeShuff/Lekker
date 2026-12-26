package app.lekker.client.domain

import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

fun today(): LocalDate = Clock.System.todayIn(TimeZoneContext.System.currentTimeZone())

/** The day on this phone's calendar of a date or a moment from the server. */
fun dayOf(iso: String): LocalDate =
    if ('T' in iso) Instant.parse(iso).toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date else LocalDate.parse(iso)

operator fun LocalDate.plus(days: Int): LocalDate = plus(days, DateTimeUnit.DAY)

private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sept", "Oct", "Nov", "Dec")

/** "5 Jan". */
fun shortDate(day: LocalDate) = "${day.day} ${months[day.month.number - 1]}"

/** "Mon, 5 Jan", with the year when it isn't this one. */
fun historyDate(day: LocalDate, today: LocalDate = today()) =
    "${day.dayOfWeek.label.take(3)}, ${shortDate(day)}" + if (day.year == today.year) "" else " ${day.year}"

/** "December". */
val Month.fullMonth: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/** "Monday". */
val DayOfWeek.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/** "Today", "Tomorrow", "Yesterday" or the day of the week. */
fun dayLabel(day: LocalDate, today: LocalDate = today()): String = when (today.daysUntil(day)) {
    0 -> "Today"
    1 -> "Tomorrow"
    -1 -> "Yesterday"
    else -> day.dayOfWeek.label
}

/** "today", "yesterday", "5 days ago", "3 weeks ago", "4 months ago". */
fun ago(day: LocalDate, today: LocalDate = today()): String {
    val days = day.daysUntil(today)
    return when {
        days <= 0 -> "today"
        days == 1 -> "yesterday"
        days < 14 -> "$days days ago"
        days < 60 -> "${(days / 7.0).roundToInt()} weeks ago"
        days < 730 -> "${(days / 30.4).roundToInt()} months ago"
        else -> "${(days / 365.0).roundToInt()} years ago"
    }
}

/** "45 min", "1 h" or "1 h 20 min". Empty for nothing. */
fun formatMinutes(minutes: Int?): String = when {
    minutes == null || minutes == 0 -> ""
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}
