package app.lekker.client.plan.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.client.domain.plus
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.MoveRequest
import app.lekker.recipes.RecipeSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanViewModelTest : ViewModelTest() {
    private val today = today()
    private val curry = MealDto(1, today.toString(), "dinner", "Curry", recipeId = 1)
    private val pie = MealDto(2, (today + 1).toString(), "dinner", "Pie", recipeId = 2, stockItemId = 5)
    private val plan get() = server.app.koin.get<PlanRepository>()

    private fun planned(test: suspend (PlanViewModel) -> Unit) = signedIn {
        server.answer("GET /api/meal-plan", listOf(curry, pie))
        val viewModel = PlanViewModel(plan, server.app.koin.get(), server.app.koin.get(), server.session, SavedStateHandle())
        until { viewModel.meals != null }
        test(viewModel)
    }

    @Test
    fun asksWhatToDoWhenADayIsTaken() = planned { viewModel ->
        server.answer("POST /api/meal-plan/1/move", curry)
        viewModel.drop(curry, today + 1)
        assertEquals(listOf("Pie"), viewModel.clash?.others?.map { it.title })
        assertEquals(listOf(today, today + 1), viewModel.meals?.map { it.day })

        viewModel.settleClash(swap = true)
        assertNull(viewModel.clash)
        assertEquals(listOf(today + 1, today), viewModel.meals?.map { it.day })
        until { "POST /api/meal-plan/1/move" in server.bodies }
        val sent = lekkerJson.decodeFromString<MoveRequest>(server.bodies.getValue("POST /api/meal-plan/1/move"))
        assertEquals(MoveRequest((today + 1).toString(), swap = true), sent)
    }

    @Test
    fun remembersHowManyDaysToShow() = planned { viewModel ->
        viewModel.showDays(3)
        viewModel.showLater()
        assertEquals((today + 3)..(today + 5), viewModel.days)
        assertEquals(today..(today + 2), PlanViewModel(plan, server.app.koin.get(), server.app.koin.get(), server.session, SavedStateHandle()).days)
    }

    @Test
    fun shopsForWhatIsCookedFromScratch() = planned { viewModel ->
        val shopping = PlanShoppingViewModel(viewModel.days, plan, server.session)
        assertEquals(listOf(curry), shopping.meals)
        shopping.toggle(curry)
        assertEquals(emptyList(), shopping.picked)
    }

    @Test
    fun plansAPickedRecipeForItsServings() = signedIn {
        server.answer("GET /api/stock", emptyList<String>())
        server.answer("POST /api/meal-plan", curry)
        val viewModel = AddMealViewModel(NewMeal(today), plan, server.app.koin.get())
        assertFalse(viewModel.chosen)
        viewModel.choose(RecipeSummary(7, "Stew", servings = 4, updatedAt = ""))
        assertFalse(viewModel.scaled)
        viewModel.servings.setTextAndPlaceCursorAtEnd("6")
        assertTrue(viewModel.scaled)
        viewModel.add()
        until { viewModel.adding.done }
        val sent = lekkerJson.decodeFromString<MealInput>(server.bodies.getValue("POST /api/meal-plan"))
        assertEquals(MealInput(today.toString(), "dinner", recipeId = 7, servings = 6), sent)
    }
}
