package app.lekker

import app.lekker.plan.MealDto
import app.lekker.plan.PlannedIngredient
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.AddedItems
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import app.lekker.plan.LastEaten
import app.lekker.photos.PhotoDto
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MealPlanTest {
    @Test
    fun `plan a week and shop for it`() = lekkerTest {
        val joe = signedIn()
        val bol = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val chilli = joe.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Chilli", "servings" to 4,
            "ingredients" to listOf(mapOf("name" to "Beef mince", "amount" to 0.5, "unit" to "kg"), mapOf("name" to "Kidney beans", "amount" to 1, "unit" to "can")),
        ))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "recipeId" to bol.id, "servings" to 2))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-22", "recipeId" to chilli.id))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-23", "title" to "Takeaway"))
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-30", "recipeId" to chilli.id))

        val week = joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-12-21&to=2026-12-27")
        assertEquals(listOf("Spaghetti bolognese", "Chilli", "Takeaway"), week.map { it.title })

        val need = joe.getJson<List<PlannedIngredient>>("/api/meal-plan/ingredients?from=2026-12-21&to=2026-12-27")
        val mince = need.single { it.name == "Beef mince" }
        // 250g for half a bolognese plus 0.5kg for the chilli, in the first unit seen.
        assertEquals(750.0, mince.amount)
        assertEquals("g", mince.unit)
        assertEquals(listOf("Spaghetti bolognese", "Chilli"), mince.recipes)

        val list = joe.getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()
        val added = joe.postJson<AddedItems>("/api/shopping-lists/${list.id}/items/bulk", obj(
            "items" to need.map { mapOf("ingredientId" to it.ingredientId, "amount" to it.amount, "unit" to it.unit, "recipeId" to it.recipeIds.first()) },
        ))
        assertEquals(need.size, added.items.size)
        assertEquals("Spaghetti bolognese", added.items.first().recipeName)
    }

    @Test
    fun `shop for only some of the planned meals`() = lekkerTest {
        val joe = signedIn()
        val bol = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val first = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "recipeId" to bol.id, "servings" to 2))
        val second = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-23", "recipeId" to bol.id, "servings" to 4))

        suspend fun mince(meals: String) =
            joe.getJson<List<PlannedIngredient>>("/api/meal-plan/ingredients?from=2026-12-21&to=2026-12-27$meals").singleOrNull { it.name == "Beef mince" }?.amount
        assertEquals(750.0, mince(""))
        // The same recipe on two days: each day can be shopped for on its own.
        assertEquals(250.0, mince("&meals=${first.id}"))
        assertEquals(500.0, mince("&meals=${second.id}"))
        assertEquals(750.0, mince("&meals=${first.id},${second.id}"))
        assertEquals(null, mince("&meals="))
        assertEquals(HttpStatusCode.BadRequest, joe.get("/api/meal-plan/ingredients?from=2026-12-21&to=2026-12-27&meals=x").status)
    }

    @Test
    fun `eat a meal from the freezer`() = lekkerTest {
        val joe = signedIn()
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first()
        val bol = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val batch = joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "recipeId" to bol.id, "quantity" to 4))
        val meal = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-24", "stockItemId" to batch.id, "servings" to 2))
        assertEquals("Spaghetti bolognese", meal.title)
        assertEquals(bol.id, meal.recipeId)

        // Freezer meals don't need shopping.
        assertEquals(0, joe.getJson<List<PlannedIngredient>>("/api/meal-plan/ingredients?from=2026-12-24&to=2026-12-24").size)

        val eaten = joe.postJson<MealDto>("/api/meal-plan/${meal.id}/done", obj("done" to true))
        assertTrue(eaten.done)
        assertEquals(2.0, joe.getJson<List<StockItemDto>>("/api/stock").single().quantity)
        // Marking done again doesn't take more.
        joe.postJson<MealDto>("/api/meal-plan/${meal.id}/done", obj("done" to true))
        assertEquals(2.0, joe.getJson<List<StockItemDto>>("/api/stock").single().quantity)
    }

    @Test
    fun `a freezer meal stays a freezer meal after the batch is used up`() = lekkerTest {
        val joe = signedIn()
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first()
        val bol = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val batch = joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "recipeId" to bol.id, "quantity" to 2))
        val meal = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-24", "stockItemId" to batch.id, "servings" to 2))
        joe.postJson<Unit>("/api/stock/${batch.id}/use", obj("quantity" to 2))

        val after = joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-12-24&to=2026-12-24").single()
        assertEquals(meal.id, after.id)
        assertTrue(after.stockGone)
        // Still not something to shop for.
        assertEquals(0, joe.getJson<List<PlannedIngredient>>("/api/meal-plan/ingredients?from=2026-12-24&to=2026-12-24").size)
        assertEquals(HttpStatusCode.BadRequest, joe.patch("/api/meal-plan/${meal.id}") { jsonBody(obj("servings" to 0)) }.status)
    }

    @Test
    fun `move and delete meals`() = lekkerTest {
        val joe = signedIn()
        val m = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "title" to "Pizza night", "slot" to "dinner"))
        val moved = joe.patchJson<MealDto>("/api/meal-plan/${m.id}", obj("date" to "2026-12-22", "slot" to "lunch"))
        assertEquals("2026-12-22", moved.date)
        assertEquals("lunch", moved.slot)
        joe.deleteOk("/api/meal-plan/${m.id}")
        assertEquals(0, joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-12-20&to=2026-12-27").size)
        assertEquals(HttpStatusCode.BadRequest, joe.get("/api/meal-plan?from=nope&to=2026-12-27").status)
    }

    @Test
    fun `move a meal to another day, swapping or combining`() = lekkerTest {
        val joe = signedIn()
        val pie = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-21", "title" to "Pie"))
        val curry = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-22", "title" to "Curry"))
        val soup = joe.postJson<MealDto>("/api/meal-plan", obj("date" to "2026-12-22", "slot" to "lunch", "title" to "Soup"))
        suspend fun week() = joe.getJson<List<MealDto>>("/api/meal-plan?from=2026-12-21&to=2026-12-27").associate { it.title to it.date }

        // Swap: the dinner on the 22nd goes to the 21st, the lunch stays put.
        assertEquals("2026-12-22", joe.postJson<MealDto>("/api/meal-plan/${pie.id}/move", obj("date" to "2026-12-22", "swap" to true)).date)
        assertEquals(mapOf("Curry" to "2026-12-21", "Soup" to "2026-12-22", "Pie" to "2026-12-22"), week())

        // Combine: both dinners end up on the same day.
        joe.postJson<MealDto>("/api/meal-plan/${curry.id}/move", obj("date" to "2026-12-22"))
        assertEquals(mapOf("Curry" to "2026-12-22", "Soup" to "2026-12-22", "Pie" to "2026-12-22"), week())

        // Swapping with an empty day is just a move.
        joe.postJson<MealDto>("/api/meal-plan/${soup.id}/move", obj("date" to "2026-12-25", "swap" to true))
        assertEquals("2026-12-25", week()["Soup"])
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/meal-plan/${soup.id}/move") { jsonBody(obj("date" to "soon")) }.status)
    }

    @Test
    fun `the plan is each recipe's history`() = lekkerTest {
        val joe = signedIn()
        val bol = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val today = LocalDate.now()
        // Never confirmed, but the day has passed: it still counts.
        val past = joe.postJson<MealDto>("/api/meal-plan", obj("date" to today.minusDays(10).toString(), "recipeId" to bol.id))
        // Cooked without planning it.
        val tonight = joe.postJson<MealDto>("/api/meal-plan", obj("date" to today.toString(), "recipeId" to bol.id, "done" to true))
        assertTrue(tonight.done)
        // Planned but not eaten yet.
        joe.postJson<MealDto>("/api/meal-plan", obj("date" to today.plusDays(2).toString(), "recipeId" to bol.id))

        val history = joe.getJson<List<MealDto>>("/api/meal-plan/history?recipeId=${bol.id}")
        assertEquals(listOf(tonight.id, past.id), history.map { it.id })
        assertEquals(listOf(LastEaten(bol.id, today.toString())), joe.getJson<List<LastEaten>>("/api/meal-plan/last-eaten"))

        val photo = joe.submitFormWithBinaryData("/api/photos", formData {
            append("file", pngBytes(), Headers.build {
                append(HttpHeaders.ContentType, "image/png")
                append(HttpHeaders.ContentDisposition, "filename=\"dinner.png\"")
            })
        }).ensureOk().body<PhotoDto>()
        val rated = joe.patchJson<MealDto>("/api/meal-plan/${tonight.id}", obj("comment" to " Too salty ", "photoIds" to listOf(photo.id)))
        assertEquals("Too salty", rated.comment)
        assertEquals(listOf(photo.id), rated.photoIds)
        assertEquals(HttpStatusCode.BadRequest, joe.patch("/api/meal-plan/${tonight.id}") { jsonBody(obj("photoIds" to listOf(9999))) }.status)

        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first()
        joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "recipeId" to bol.id, "quantity" to 3, "mealId" to tonight.id))
        val after = joe.getJson<List<MealDto>>("/api/meal-plan/history?recipeId=${bol.id}").first()
        assertEquals(3.0, after.leftovers)
        assertEquals(listOf(photo.id), after.photoIds)

        // Taking it off the plan takes it out of the history.
        joe.deleteOk("/api/meal-plan/${tonight.id}")
        assertEquals(listOf(LastEaten(bol.id, past.date)), joe.getJson<List<LastEaten>>("/api/meal-plan/last-eaten"))
    }
}
