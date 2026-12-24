package app.lekker.client.plan.domain

import app.lekker.plan.MealDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class MealsTest {
    private val monday = LocalDate(2026, 12, 21)
    private val tuesday = LocalDate(2026, 12, 22)
    private val curry = MealDto(1, "2026-12-21", "dinner", "Curry", recipeId = 1)
    private val pie = MealDto(2, "2026-12-22", "dinner", "Pie", recipeId = 2)
    private val porridge = MealDto(3, "2026-12-22", "breakfast", "Porridge")
    private val meals = listOf(curry, pie, porridge)

    private fun List<MealDto>.days() = map { it.day.day }

    @Test
    fun movesAMealAndLeavesTheOthers() = assertEquals(listOf(22, 22, 22), meals.moving(curry, tuesday, swap = false).days())

    @Test
    fun swapsOnlyMealsInTheSameSlot() {
        val swapped = meals.moving(curry, tuesday, swap = true)
        assertEquals(listOf(22, 21, 22), swapped.days())
        assertEquals(swapped, swapped.moving(curry, tuesday, swap = true))
    }

    @Test
    fun pastAndDoneMealsAreEaten() {
        assertTrue(curry.isEaten(tuesday))
        assertFalse(pie.isEaten(tuesday))
        assertTrue(pie.copy(done = true).isEaten(monday))
    }

    @Test
    fun onlyShopsForRecipesStillToCook() {
        assertEquals(listOf(curry), listOf(curry, porridge, pie.copy(done = true), pie.copy(stockItemId = 4)).filter { it.needsShopping() })
    }

    @Test
    fun namesDaysInASentence() {
        assertEquals("today", dayInSentence(monday, monday))
        assertEquals("Tuesday", dayInSentence(tuesday, LocalDate(2026, 12, 1)))
    }
}
