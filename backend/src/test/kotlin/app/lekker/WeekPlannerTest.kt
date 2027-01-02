package app.lekker

import app.lekker.plan.NightKind
import app.lekker.plan.SuggestionReason
import app.lekker.plan.WeekPlanner
import app.lekker.plan.WeekPlanner.Batch
import app.lekker.plan.WeekPlanner.Dish
import app.lekker.plan.WeekPlanner.FixedMeal
import app.lekker.plan.WeekPlanner.Night
import app.lekker.plan.WeekPlanner.Traits
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeekPlannerTest {
    private val monday = LocalDate.parse("2027-01-04")
    private var ids = 0L

    private fun dish(name: String, minutes: Int?, vararg daysAgo: Long, tags: List<String> = emptyList(), prep: Int? = 0) =
        Dish(++ids, name, tags, minutes?.let { prep }, minutes, daysAgo.sortedDescending().map(monday::minusDays))

    private fun nights(vararg kinds: NightKind) = kinds.mapIndexed { i, k -> Night(monday.plusDays(i.toLong()), k) }
    private fun names(picks: List<WeekPlanner.Pick>) = picks.map { it.dish?.name ?: it.batch?.name }

    @Test
    fun `quick nights get quick meals and free nights get big cooks`() {
        val dishes = listOf(
            dish("Roast", 120, 10, 30, 50), dish("Burgers", 10, 10, 30, 50), dish("Unknown time", null, 8, 9, 10, 11),
        )
        assertEquals(listOf("Burgers", "Roast"), names(WeekPlanner(dishes).plan(nights(NightKind.QUICK, NightKind.FREE))))
        assertEquals(listOf("Roast", "Burgers"), names(WeekPlanner(dishes).plan(nights(NightKind.FREE, NightKind.QUICK))))
        assertEquals(emptyList(), WeekPlanner(dishes).plan(nights(NightKind.OUT)))
    }

    @Test
    fun `a night with tags only gets a dish with all of them`() {
        val dishes = listOf(
            dish("Steak", 30, 10, 20, 30), dish("Carbonara", 30, 12, 22, tags = listOf("pasta")),
            dish("Pesto pasta", 30, 50, tags = listOf("pasta", "vegetarian")),
        )
        fun night(day: Long, vararg tags: String) = Night(monday.plusDays(day), NightKind.NORMAL, tags.toSet())
        fun week(vararg nights: Night) = names(WeekPlanner(dishes).plan(nights.toList()))
        assertEquals(listOf("Carbonara"), week(night(0, "pasta")))
        assertEquals(listOf("Pesto pasta"), week(night(0, "pasta", "vegetarian")))
        assertEquals(emptyList(), week(night(0, "fish")))
        // Two nights of pasta in a row are fine when they're asked for, and the one with less choice goes first.
        assertEquals(listOf("Carbonara", "Pesto pasta"), week(night(0, "pasta"), night(1, "vegetarian")))
        assertEquals(listOf("Carbonara", "Pesto pasta", "Steak"), week(night(0, "pasta"), night(1, "pasta", "vegetarian"), night(2)))
    }

    @Test
    fun `a night with tags only gets a freezer meal that has them`() {
        val batches = listOf(Batch(1, "Stew", null, emptyList(), 1, monday.minusDays(9)), Batch(2, "Dahl", 7, listOf("vegetarian"), 1, monday))
        assertEquals(listOf("Dahl"), names(WeekPlanner(emptyList(), batches = batches).plan(listOf(Night(monday, NightKind.QUICK, setOf("vegetarian"))))))
    }

    @Test
    fun `meals eaten more, and more recently, come first`() {
        val dishes = listOf(dish("Rare", 30, 80), dish("Usual", 30, 10, 24, 38), dish("Used to be usual", 30, 50, 64, 78))
        assertEquals(listOf("Usual"), names(WeekPlanner(dishes).plan(nights(NightKind.NORMAL))))
    }

    @Test
    fun `one old favourite comes back a week`() {
        val old = (1..3).map { dish("Old $it", 30, 200, 220, 240, 260) }
        val usual = (1..8).map { dish("Usual $it", 30, 12, 24, 36) }
        fun favourites(perWeek: Int, kept: List<FixedMeal> = emptyList(), count: Int = 7) =
            WeekPlanner(old + usual, kept = kept, favouritesPerWeek = perWeek).plan(nights(*Array(count) { NightKind.NORMAL }))
                .count { it.reason == SuggestionReason.FAVOURITE }
        assertEquals(0, favourites(0))
        assertEquals(1, favourites(1))
        assertEquals(2, favourites(2))
        // The week's favourite is one of the meals being kept, so swapping another night doesn't add a second.
        assertEquals(0, favourites(1, listOf(FixedMeal(monday.plusDays(3), "Old 1", old[0].recipeId)), count = 1))
    }

    @Test
    fun `an old favourite was eaten often, long ago for how often it was eaten`() {
        assertTrue(WeekPlanner.isOldFavourite(dish("a", 30, 100, 110, 120), monday))
        assertFalse(WeekPlanner.isOldFavourite(dish("Eaten twice", 30, 100, 110), monday))
        assertFalse(WeekPlanner.isOldFavourite(dish("Eaten lately", 30, 60, 70, 80), monday))
        assertFalse(WeekPlanner.isOldFavourite(dish("Twice a year", 30, 100, 280, 460), monday))
    }

    @Test
    fun `a night stays empty rather than repeat a meal within the week`() {
        val dishes = listOf(dish("Burgers", 10, 10, 20, 30))
        assertEquals(1, WeekPlanner(dishes).plan(nights(NightKind.NORMAL, NightKind.NORMAL, NightKind.NORMAL)).size)
        val planned = listOf(FixedMeal(monday.minusDays(2), "Burgers", dishes[0].recipeId))
        assertEquals(emptyList(), WeekPlanner(dishes, planned).plan(nights(NightKind.NORMAL)))
    }

    @Test
    fun `two recipes for one dish aren't both used in a week`() {
        val dishes = listOf(dish("Bolognese", 30, 10, 20, 30), dish("Slow cooker bolognese", 30, 10, 20, 30), dish("Fish pie", 30, 70))
        assertEquals(setOf("Fish pie"), names(WeekPlanner(dishes, listOf(FixedMeal(monday.minusDays(3), "leftover bolognese"))).plan(nights(NightKind.NORMAL, NightKind.NORMAL))).toSet())
    }

    @Test
    fun `the same kind of meal isn't suggested two nights running`() {
        val dishes = listOf(dish("Carbonara", 30, 10, 20, 30), dish("Tuna bake", 30, 10, 20, 30, tags = listOf("pasta")), dish("Burgers", 30, 10, 20, 30))
        assertEquals("Burgers", names(WeekPlanner(dishes).plan(nights(NightKind.NORMAL, NightKind.NORMAL, NightKind.NORMAL)))[1])
    }

    @Test
    fun `the oldest freezer batch goes on a quick night, as often as it lasts`() {
        val batches = listOf(
            Batch(1, "Stew", null, emptyList(), 1, monday.minusDays(5)), Batch(2, "Curry", null, emptyList(), 1, monday.minusDays(50)),
        )
        val picks = WeekPlanner(listOf(dish("Burgers", 10, 12, 24)), batches = batches).plan(nights(NightKind.NORMAL, NightKind.QUICK))
        assertEquals(listOf("Burgers", "Curry"), names(picks))
        assertEquals(SuggestionReason.FREEZER, picks[1].reason)
        assertEquals(2, WeekPlanner(emptyList(), batches = batches).plan(nights(NightKind.QUICK, NightKind.QUICK, NightKind.QUICK)).size)
    }

    @Test
    fun `slow cooker recipes count their prep only`() {
        assertEquals(10, WeekPlanner.effortMinutes(dish("Slow Cooker Korma", 180, prep = 10)))
        assertEquals(15, WeekPlanner.effortMinutes(dish("Beef stew", 300, prep = 15, tags = listOf("slowcooker"))))
        assertEquals(315, WeekPlanner.effortMinutes(dish("Beef stew", 300, prep = 15)))
        assertNull(WeekPlanner.effortMinutes(dish("Couscous", null)))
    }

    @Test
    fun `another seed gives another week, and the same one repeats itself`() {
        val dishes = (1..20).map { dish("Dish $it", 30, 10L + it, 40L + it) }
        fun week(seed: Int) = names(WeekPlanner(dishes, seed = seed).plan(nights(*Array(7) { NightKind.NORMAL })))
        assertEquals(week(3), week(3))
        assertTrue(week(3) != week(4))
    }

    @Test
    fun `works out what sort of meal it is`() {
        assertEquals(setOf("pie", "potato"), Traits.of("Chicken pie with mash", emptyList()).kinds)
        assertEquals(emptySet(), Traits.of("A piece of toast", emptyList()).kinds)
        assertEquals("bolognese", Traits.of("Truly, The Best-Ever Bolognese Sauce", emptyList()).dish)
        assertEquals("stew", Traits.of("Slow-cooker beef stew", emptyList()).dish)
    }
}
