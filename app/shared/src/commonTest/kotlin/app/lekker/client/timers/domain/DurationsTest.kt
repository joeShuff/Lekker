package app.lekker.client.timers.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private const val MIN = 60
private const val HOUR = 3600

/** The same cases as the web app's durations.test.ts. */
class DurationsTest {
    /** Each time found, as text, low and high. */
    private fun times(text: String) = findDurations(text).map { Triple(it.text, it.low, it.high) }

    @Test
    fun findsATimeInAStep() {
        fun check(text: String, match: String, seconds: Int) = assertEquals(listOf(Triple(match, seconds, null)), times(text), text)
        check("bake for 25 minutes until golden", "25 minutes", 25 * MIN)
        check("rest 10 mins.", "10 mins", 10 * MIN)
        check("rest 1 min", "1 min", MIN)
        check("boil 5m", "5m", 5 * MIN)
        check("blitz for 30 seconds", "30 seconds", 30)
        check("blitz 45 secs", "45 secs", 45)
        check("blitz 20 sec", "20 sec", 20)
        check("blitz 20s", "20s", 20)
        check("roast 2 hrs", "2 hrs", 2 * HOUR)
        check("roast 1 hr", "1 hr", HOUR)
        check("prove 3h", "3h", 3 * HOUR)
        check("a 30-minute rest", "30-minute", 30 * MIN)
        check("Simmer 20 MINUTES", "20 MINUTES", 20 * MIN)
        check("cook for five minutes", "five minutes", 5 * MIN)
        check("simmer for 1 hr 30 mins", "1 hr 30 mins", 90 * MIN)
        check("1 hour 15 minutes", "1 hour 15 minutes", 75 * MIN)
        check("1 hour and 15 minutes", "1 hour and 15 minutes", 75 * MIN)
        check("1h 5m", "1h 5m", 65 * MIN)
        check("1h30", "1h30", 90 * MIN)
        check("2 minutes 30 seconds", "2 minutes 30 seconds", 150)
    }

    @Test
    fun readsFractions() {
        fun check(time: String, seconds: Int) = assertEquals(listOf(Triple(time, seconds, null)), times("cook for $time, then stir"), time)
        check("1½ hours", 90 * MIN)
        check("1 ½ hours", 90 * MIN)
        check("1 1/2 hours", 90 * MIN)
        check("1-1/2 hours", 90 * MIN)
        check("1.5 hours", 90 * MIN)
        check("½ hour", 30 * MIN)
        check("3/4 hour", 45 * MIN)
        check("half an hour", 30 * MIN)
        check("an hour", HOUR)
        check("an hour and a half", 90 * MIN)
        check("2 and a half hours", 150 * MIN)
    }

    @Test
    fun readsRanges() {
        fun check(time: String, low: Int, high: Int) = assertEquals(listOf(Triple(time, low, high)), times("Cook for $time until done."), time)
        check("10–15 minutes", 10 * MIN, 15 * MIN)
        check("10 to 15 mins", 10 * MIN, 15 * MIN)
        check("20-25 min", 20 * MIN, 25 * MIN)
        check("3 or 4 minutes", 3 * MIN, 4 * MIN)
        check("1–1½ hours", HOUR, 90 * MIN)
        check("45 minutes to 1 hour", 45 * MIN, HOUR)
        check("30 secs - 1 min", 30, MIN)
        check("1 hour to 1 hour 15 minutes", HOUR, 75 * MIN)
        check("24-48 hours", 24 * HOUR, 48 * HOUR)
    }

    @Test
    fun findsSeveralTimesInOneStep() {
        assertEquals(
            listOf(Triple("3 to 4 minutes", 3 * MIN, 4 * MIN), Triple("1 hr 15 mins", 75 * MIN, null), Triple("10 minutes", 10 * MIN, null)),
            times("Fry 3 to 4 minutes a side, simmer 1 hr 15 mins, rest for 10 minutes"),
        )
        assertEquals(
            listOf(Triple("5 minutes", 5 * MIN, null), Triple("1 minute", MIN, null)),
            times("5 minutes or 1 minute in a microwave"),
        )
    }

    @Test
    fun keepsThePositionInTheText() =
        assertEquals(listOf(Duration(14, "20 minutes", 20 * MIN)), findDurations("Heat to 180 - 20 minutes"))

    @Test
    fun ignoresWhatIsNotATime() {
        val steps = listOf(
            "Heat the oven to 180°C (350°F), 160C fan/gas 4",
            "Cut into 2 cm cubes, or 5mm slices",
            "Roll out to 1-1.5 cm thick",
            "Add 200 ml milk, 50 g sugar, 2 tbsp honey and 1 lb mince",
            "Halve the 2 small shallots and 3 mushrooms",
            "Serves 4 to 6",
            "Add 2 handfuls of spinach and 10 mint leaves",
            "Take a second pan and stir for a few minutes",
            "Spread over 2 m² of tray",
            "Rest for 0 minutes",
        )
        steps.forEach { assertEquals(emptyList(), times(it), it) }
    }

    @Test
    fun formatsSeconds() {
        assertEquals("1 h 15 min", formatSeconds(75 * MIN))
        assertEquals("1 min 30 sec", formatSeconds(90))
        assertEquals("45 sec", formatSeconds(45))
    }

    @Test
    fun picksSliderStepsThatReachBothEnds() {
        assertEquals(30, rangeStep(10 * MIN, 15 * MIN))
        assertEquals(60, rangeStep(45 * MIN, 75 * MIN))
        assertEquals(300, rangeStep(24 * HOUR, 48 * HOUR))
        assertEquals(1, rangeStep(10, 12))
    }

    @Test
    fun searchesTextFullOfNumbersAndGapsQuickly() {
        val took = measureTime {
            for (text in listOf("1".repeat(20_000), "1 ".repeat(10_000), "1" + " ".repeat(20_000), "1 - ".repeat(5_000))) findDurations(text)
        }
        assertTrue(took < 30.seconds, "Took $took")
    }
}
