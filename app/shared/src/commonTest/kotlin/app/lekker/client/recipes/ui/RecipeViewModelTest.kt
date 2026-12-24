package app.lekker.client.recipes.ui

import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import kotlin.test.Test
import kotlin.test.assertEquals

class RecipeViewModelTest : ViewModelTest() {
    private val curry = MealDto(1, today().toString(), "dinner", "Curry", recipeId = 1)

    /** The page of a recipe for 4, with [planned] for today. */
    private fun recipe(planned: List<MealDto>, test: suspend (RecipeViewModel) -> Unit) = signedIn {
        server.answers["GET /api/recipes/1"] = """{"id":1,"name":"Curry","servings":4,"createdAt":"","updatedAt":""}"""
        server.answer("GET /api/meal-plan", planned)
        server.answer("POST /api/meal-plan", curry.copy(done = true))
        server.answer("POST /api/meal-plan/1/done", curry.copy(done = true))
        val koin = server.app.koin
        val viewModel = RecipeViewModel(1, 0, koin.get(), koin.get(), koin.get(), koin.get(), koin.get(), SavedStateHandle())
        until { viewModel.recipe != null && koin.get<PlanRepository>().meals(today()..today()).value != null }
        test(viewModel)
    }

    @Test
    fun madeItTicksOffTodaysPlan() = recipe(listOf(curry)) { viewModel ->
        viewModel.madeIt()
        until { viewModel.eaten != null }
        assertEquals(setOf("POST /api/meal-plan/1/done"), server.bodies.keys)
    }

    @Test
    fun madeItWithoutAPlanAddsItForTheChosenServings() = recipe(emptyList()) { viewModel ->
        assertEquals(4, viewModel.servings)
        viewModel.changeServings(6)
        assertEquals(1.5, viewModel.scale)
        viewModel.madeIt()
        until { viewModel.eaten != null }
        val sent = lekkerJson.decodeFromString<MealInput>(server.bodies.getValue("POST /api/meal-plan"))
        assertEquals(MealInput(today().toString(), recipeId = 1, servings = 6, done = true), sent)
    }
}
