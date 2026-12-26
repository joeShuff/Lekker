package app.lekker.client.plan.ui

import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.client.domain.plus
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.reasonText
import app.lekker.client.ui.components.string
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MealsInput
import app.lekker.plan.NightKind
import app.lekker.plan.SuggestRequest
import app.lekker.plan.SuggestedMeal
import app.lekker.plan.SuggestionReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

private const val SUGGEST = "POST /api/meal-plan/suggest"

class FillWeekViewModelTest : ViewModelTest() {
    private val today = today()
    private val tomorrow = today + 1
    private val roux = SuggestedMeal(today.toString(), "Roux", SuggestionReason.REGULAR, recipeId = 1, servings = 4)
    private val pie = SuggestedMeal(tomorrow.toString(), "Pie", SuggestionReason.FREEZER, recipeId = 2, stockItemId = 9, servings = 2)

    /** Two empty nights, today and tomorrow, and a third with a dinner. */
    private fun filling(test: suspend (FillWeekViewModel) -> Unit) = signedIn {
        server.answer("GET /api/meal-plan", listOf(MealDto(5, (today + 2).toString(), "dinner", title = "Soup"), MealDto(6, today.toString(), "lunch", title = "Toast")))
        server.answer(SUGGEST, listOf(roux, pie))
        val viewModel = FillWeekViewModel(today + -1..today + 2, server.app.koin.get(), server.app.koin.get(), server.session)
        until { viewModel.nights != null }
        test(viewModel)
    }

    private suspend fun FillWeekViewModel.settled() = until { !suggesting.busy }

    private fun asked() = lekkerJson.decodeFromString<SuggestRequest>(server.bodies.getValue(SUGGEST))

    @Test
    fun suggestsForEmptyNightsAndAddsThem() = filling { viewModel ->
        assertEquals(listOf(today, tomorrow), viewModel.nights)
        viewModel.setKind(today, NightKind.VISITORS)
        viewModel.chooseFavourites(3)
        viewModel.suggest()
        viewModel.settled()
        assertEquals(3, asked().favourites)
        assertEquals(listOf(NightKind.VISITORS, NightKind.NORMAL), asked().nights.map { it.kind })
        assertEquals("6", viewModel.servingsBox(today)?.string)
        assertNull(viewModel.servingsBox(tomorrow))

        server.answers["POST /api/meal-plan/bulk"] = "[]"
        viewModel.accept()
        until { viewModel.adding.done }
        assertEquals(
            listOf(MealInput(today.toString(), recipeId = 1, servings = 6), MealInput(tomorrow.toString(), stockItemId = 9, servings = 2)),
            lekkerJson.decodeFromString<MealsInput>(server.bodies.getValue("POST /api/meal-plan/bulk")).meals,
        )
    }

    @Test
    fun swapsOneAndKeepsTheRest() = filling { viewModel ->
        viewModel.suggest()
        viewModel.settled()
        server.answer(SUGGEST, listOf(roux.copy(date = tomorrow.toString(), recipeId = 3, title = "Leeks")))
        viewModel.swap(pie)
        viewModel.settled()
        assertEquals(setOf(9L), asked().avoidStock)
        assertEquals(listOf(1L), asked().keep.map { it.recipeId })
        assertEquals(listOf("Roux", "Leeks"), viewModel.chosen.map { it.title })
    }

    @Test
    fun leavesNightsEmptyAndLocksThem() = filling { viewModel ->
        viewModel.suggest()
        viewModel.settled()
        viewModel.toggleLock(today)
        viewModel.remove(tomorrow)
        assertEquals(false, viewModel.canTryAgain)
        assertEquals(listOf("Roux"), viewModel.chosen.map { it.title })
        viewModel.undoRemove(tomorrow)
        assertEquals(true, viewModel.canTryAgain)
        assertEquals(listOf("Roux", "Pie"), viewModel.chosen.map { it.title })
    }

    @Test
    fun saysWhy() {
        val day = LocalDate.parse("2026-12-24")
        assertEquals("Regular, last had 3 December", reasonText(roux.copy(lastEaten = "2026-12-03"), day))
        assertEquals("From the freezer, put away November 2025", reasonText(pie.copy(frozenOn = "2025-11-03"), day))
        assertEquals("Old favourite: had 4 times, last in May 2026", reasonText(roux.copy(reason = SuggestionReason.FAVOURITE, timesEaten = 4, lastEaten = "2026-05-03"), day))
    }
}
