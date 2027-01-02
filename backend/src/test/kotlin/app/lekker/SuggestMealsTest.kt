package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.plan.MealDto
import app.lekker.plan.SuggestedMeal
import app.lekker.plan.SuggestionReason
import app.lekker.recipes.RecipeDetail
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class SuggestMealsTest {
    private val today = LocalDate.now()

    private suspend fun HttpClient.recipe(name: String, minutes: Int, tag: String = "dinner", vararg daysAgo: Long): RecipeDetail {
        val recipe = postJson<RecipeDetail>("/api/recipes", obj("name" to name, "servings" to 4, "cookMinutes" to minutes, "tags" to listOf(tag)))
        daysAgo.forEach { postJson<MealDto>("/api/meal-plan", obj("date" to "${today.minusDays(it)}", "recipeId" to recipe.id)) }
        return recipe
    }

    private fun nights(vararg kinds: String) = kinds.mapIndexed { i, k -> mapOf("date" to "${today.plusDays(i + 1L)}", "kind" to k) }
    private suspend fun HttpClient.suggest(vararg pairs: Pair<String, Any?>) = postJson<List<SuggestedMeal>>("/api/meal-plan/suggest", obj(*pairs))

    @Test
    fun `suggests dinners from this household's history without planning them`() = lekkerTest {
        val joe = signedIn()
        val burgers = joe.recipe("Burgers", 10, "dinner", 10, 20, 30)
        joe.recipe("Christmas parsnips", 10, "christmas dinner", 10, 20, 30)
        val pie = joe.recipe("Old pie", 90, "dinner", 200, 220, 240)

        val picks = joe.suggest("nights" to nights("quick", "free", "out"))
        assertEquals(listOf(burgers.id, pie.id), picks.map { it.recipeId })
        assertEquals(listOf(SuggestionReason.REGULAR, SuggestionReason.FAVOURITE), picks.map { it.reason })
        assertEquals("${today.minusDays(200)}", picks[1].lastEaten)
        assertEquals(3, picks[1].timesEaten)
        assertEquals(90, picks[1].totalMinutes)
        assertEquals(0, joe.getJson<List<MealDto>>("/api/meal-plan?from=$today&to=${today.plusDays(7)}").size)

        // Turned down, so something else or nothing.
        assertEquals(emptyList(), joe.suggest("nights" to nights("quick"), "avoidRecipes" to listOf(burgers.id)))
    }

    @Test
    fun `tags on a night match whole tags`() = lekkerTest {
        val joe = signedIn()
        joe.recipe("Burgers", 10, "dinner", 10, 20, 30)
        joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Bake", "servings" to 4, "tags" to listOf("dinner", "not vegetarian")))
        val curry = joe.postJson<RecipeDetail>("/api/recipes", obj("name" to "Curry", "servings" to 4, "tags" to listOf("dinner", "vegetarian")))
        fun night(tag: String) = listOf(mapOf("date" to "${today.plusDays(1)}", "tags" to listOf(tag)))
        assertEquals(listOf(curry.id), joe.suggest("nights" to night(" Vegetarian ")).map { it.recipeId })
        assertEquals(emptyList(), joe.suggest("nights" to night("fish")))
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/meal-plan/suggest") { jsonBody(obj("nights" to night("x".repeat(201)))) }.status)
    }

    @Test
    fun `nights with a dinner are left alone`() = lekkerTest {
        val joe = signedIn()
        joe.recipe("Burgers", 10, "dinner", 10, 20, 30)
        joe.recipe("Curry", 10, "dinner", 11, 21, 31)
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "${today.plusDays(1)}", "title" to "Takeaway"))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "${today.plusDays(2)}", "title" to "Porridge", "slot" to "breakfast"))
        assertEquals(listOf("${today.plusDays(2)}"), joe.suggest("nights" to nights("normal", "normal")).map { it.date })
    }

    @Test
    fun `freezer meals leave enough for what's already planned`() = lekkerTest {
        val joe = signedIn()
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first { it.kind == "freezer" }
        val batch = joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "name" to "Stew", "quantity" to 4))
        val pick = joe.suggest("nights" to nights("quick", "quick")).single()
        assertEquals(batch.id, pick.stockItemId)
        assertEquals(2, pick.servings)
        assertEquals(SuggestionReason.FREEZER, pick.reason)
        assertEquals(emptyList(), joe.suggest("nights" to nights("quick"), "freezer" to false))

        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "${today.plusDays(20)}", "stockItemId" to batch.id, "servings" to 3))
        assertEquals(emptyList(), joe.suggest("nights" to nights("quick")))
    }

    @Test
    fun `accepting plans every night or none`() = lekkerTest {
        val joe = signedIn()
        val burgers = joe.recipe("Burgers", 10)
        fun meals(vararg days: Long) = obj("meals" to days.map { mapOf("date" to "${today.plusDays(it)}", "recipeId" to burgers.id) })
        assertEquals(2, joe.postJson<List<MealDto>>("/api/meal-plan/bulk", meals(1, 2)).size)

        val clash = joe.post("/api/meal-plan/bulk") { jsonBody(meals(2, 3)) }
        assertEquals(HttpStatusCode.Conflict, clash.status)
        assertEquals(2, joe.getJson<List<MealDto>>("/api/meal-plan?from=$today&to=${today.plusDays(7)}").size)
    }

    @Test
    fun `refuses past nights and other households' recipes`() = lekkerTest {
        val joe = signedIn()
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/meal-plan/suggest") {
            jsonBody(obj("nights" to listOf(mapOf("date" to "${today.minusDays(1)}", "kind" to "normal"))))
        }.status)
        joe.recipe("Burgers", 10, "dinner", 10, 20, 30)
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Other"))
        assertEquals(emptyList(), joe.suggest("nights" to nights("normal")))
    }
}
