package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.core.db
import app.lekker.core.now
import app.lekker.household.Invite
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.Purchases
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import app.lekker.usesoon.UseSoonItem
import app.lekker.usesoon.UseSoonList
import app.lekker.usesoon.guessKeepDays
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UseSoonTest {
    private val today = LocalDate.now()

    /** Ticks [name] off the first list, as if it was bought [daysAgo] days ago. */
    private suspend fun HttpClient.buy(name: String, daysAgo: Long = 0, vararg extra: Pair<String, Any?>) {
        val list = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()
        val item = postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", mapOf("name" to name, *extra))
        postJson<ShoppingItemDto>("/api/shopping-items/${item.id}/check")
        postJson<Unit>("/api/shopping-lists/${list.id}/clear-checked")
        runBlocking {
            db {
                val last = Purchases.selectAll().maxOf { it[Purchases.id].value }
                Purchases.update({ Purchases.id eq last }) { it[boughtAt] = now().minusDays(daysAgo) }
            }
        }
    }

    private suspend fun HttpClient.soon() = getJson<UseSoonList>("/api/use-soon")
    private suspend fun HttpClient.names() = soon().items.map { it.name }
    private suspend fun HttpClient.item(name: String): UseSoonItem = soon().items.single { it.name == name }
    private suspend fun HttpClient.plan(recipe: RecipeDetail, date: LocalDate) =
        postJson<MealDto>("/api/meal-plan", obj("date" to date.toString(), "recipeId" to recipe.id))
    private suspend fun HttpClient.recipe(name: String, vararg ingredients: Any) =
        postJson<RecipeDetail>("/api/recipes", obj("name" to name, "servings" to 2, "ingredients" to ingredients.map { if (it is String) mapOf("name" to it) else it }, "steps" to emptyList<Any>()))

    @Test
    fun `guesses how long fresh food keeps, and leaves the rest alone`() {
        val days = { name: String -> guessKeepDays(name, null, null) }
        assertEquals(5, days("Broccoli"))
        assertEquals(7, days("tomatoes"))
        assertEquals(14, days("Cream cheese"))
        assertEquals(2, days("chicken thighs"))
        assertEquals(3, days("strawberries"))
        for (name in listOf("chicken stock", "Tinned tomatoes", "coconut milk", "peanut butter", "ice cream", "mince pie filling", "toilet roll", "peas", "cat litter", "Danpak")) {
            assertNull(days(name), name)
        }
        assertNull(guessKeepDays("pizza", "frozen", null))
        assertNull(guessKeepDays("chicken", null, "Frozen"))
        assertNull(guessKeepDays("milk", null, "Cupboard"))
        // Unknown names go by their aisle.
        assertEquals(7, guessKeepDays("romanesco", null, "Fruit & veg"))
        assertNull(guessKeepDays("romanesco", null, "Other"))
        // An aisle of the household's own doesn't get in the way.
        assertEquals(7, guessKeepDays("milk", null, "Back wall"))
    }

    @Test
    fun `shopping shows up as it gets old, soonest first, then drops off`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Grapes", 5)
        joe.buy("Broccoli", 5)
        joe.buy("Quiche", 7)
        joe.buy("Carrots", 1)
        joe.buy("Lettuce", 9)
        joe.buy("Toilet paper", 9)
        assertEquals(listOf("Quiche", "Broccoli", "Grapes"), joe.names())
        val broccoli = joe.item("Broccoli")
        assertEquals(today.toString(), broccoli.bestBy)
        assertEquals(today.minusDays(5).toString(), broccoli.since)
        assertEquals(5, broccoli.keepDays)

        // A fresh lot means the old one has gone, whichever way it's spelled.
        joe.buy("grape")
        assertEquals(listOf("Quiche", "Broccoli"), joe.names())
    }

    @Test
    fun `cooking something clears it, and a meal in time covers it`() = lekkerTest {
        val joe = signedIn()
        val mash = joe.recipe("Bangers and mash", "Sausage", mapOf("name" to "Broccoli", "optional" to true))
        joe.buy("Sausages", 4)
        joe.buy("Broccoli", 4)

        val meal = joe.plan(mash, today)
        val sausages = joe.item("Sausages")
        assertEquals("Bangers and mash", sausages.meal?.title)
        assertTrue(sausages.covered)
        // Optional ingredients may not go in.
        assertNull(joe.item("Broccoli").meal)

        joe.postJson<MealDto>("/api/meal-plan/${meal.id}/done", obj("done" to true))
        assertEquals(listOf("Broccoli"), joe.names())
        joe.postJson<MealDto>("/api/meal-plan/${meal.id}/done", obj("done" to false))

        // Too late to help, so it still needs eating.
        joe.postJson<MealDto>("/api/meal-plan/${meal.id}/move", obj("date" to today.plusDays(6).toString()))
        assertEquals(false, joe.item("Sausages").covered)
        assertEquals(today.plusDays(6).toString(), joe.item("Sausages").meal?.date)

        // A day that has passed counts as eaten, but not one from before it was bought.
        joe.postJson<MealDto>("/api/meal-plan/${meal.id}/move", obj("date" to today.minusDays(6).toString()))
        assertNull(joe.item("Sausages").meal)
        joe.postJson<MealDto>("/api/meal-plan/${meal.id}/move", obj("date" to today.minusDays(2).toString()))
        assertEquals(listOf("Broccoli"), joe.names())
    }

    @Test
    fun `use up, snooze and freeze shopping`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Broccoli", 5)
        joe.buy("Quiche", 5)
        joe.buy("Sausages", 5, "amount" to 400, "unit" to "g")
        joe.postJson<Unit>("/api/use-soon/shopping/${joe.item("Broccoli").id}/used")
        joe.postJson<Unit>("/api/use-soon/shopping/${joe.item("Quiche").id}/snooze", obj("days" to 2))
        assertEquals(listOf("Sausages"), joe.names())

        joe.postJson<Unit>("/api/use-soon/shopping/${joe.item("Sausages").id}/freeze")
        assertEquals(emptyList(), joe.names())
        val frozen = joe.getJson<List<StockItemDto>>("/api/stock").single()
        assertEquals(listOf("Sausages", "freezer", 400.0, "g"), listOf(frozen.name, frozen.locationKind, frozen.quantity, frozen.unit))
    }

    @Test
    fun `putting shopping away by hand takes it off the list`() = lekkerTest {
        val joe = signedIn()
        val freezer = joe.getJson<List<LocationDto>>("/api/storage").first { it.kind == "freezer" }
        joe.buy("Chicken thighs", 1)
        assertEquals(listOf("Chicken thighs"), joe.names())
        joe.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer.id, "name" to "chicken thighs"))
        assertEquals(emptyList(), joe.names())
    }

    @Test
    fun `leftovers in the fridge count, and stay until they're gone`() = lekkerTest {
        val joe = signedIn()
        val places = joe.getJson<List<LocationDto>>("/api/storage")
        val recipe = joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val batch = joe.postJson<StockItemDto>("/api/stock", obj(
            "locationId" to places.first { it.kind == "fridge" }.id, "recipeId" to recipe.id, "quantity" to 2, "addedAt" to today.minusDays(9).toString(),
        ))
        val item = joe.item("Spaghetti bolognese")
        assertEquals(listOf("stock", batch.id, "Leftovers", 2), listOf(item.source, item.id, item.keepName, item.keepDays))
        assertEquals(today.minusDays(7).toString(), item.bestBy)

        joe.postJson<Unit>("/api/use-soon/stock/${batch.id}/snooze", obj("days" to 1))
        assertEquals(emptyList(), joe.names())
        joe.putJson<Unit>("/api/use-soon/keep-times", obj("name" to "Leftovers", "days" to 3))

        val other = joe.postJson<StockItemDto>("/api/stock", obj("locationId" to places.first { it.kind == "fridge" }.id, "recipeId" to recipe.id, "quantity" to 2))
        assertEquals(3, joe.item("Spaghetti bolognese").keepDays)
        joe.postJson<Unit>("/api/use-soon/stock/${other.id}/freeze")
        assertEquals("freezer", joe.getJson<List<StockItemDto>>("/api/stock").single { it.id == other.id }.locationKind)
        assertEquals(emptyList(), joe.names())
        joe.postJson<Unit>("/api/use-soon/stock/${batch.id}/used")
        assertEquals(listOf(other.id), joe.getJson<List<StockItemDto>>("/api/stock").map { it.id })
    }

    @Test
    fun `the household can correct a guess or hide something`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Broccoli", 5)
        joe.buy("Danpak", 5)
        joe.putJson<Unit>("/api/use-soon/keep-times", obj("name" to "broccoli", "days" to 7))
        assertEquals(today.plusDays(2).toString(), joe.item("Broccoli").bestBy)
        // Something there was no guess for.
        joe.putJson<Unit>("/api/use-soon/keep-times", obj("name" to "Danpak", "days" to 6))
        assertEquals(listOf("Danpak", "Broccoli"), joe.names())

        joe.putJson<Unit>("/api/use-soon/keep-times", obj("name" to "Broccoli", "hidden" to true))
        assertEquals(listOf("Danpak"), joe.names())
        assertEquals(listOf("broccoli"), joe.soon().hidden)
        // Showing it again keeps the corrected days.
        joe.putJson<Unit>("/api/use-soon/keep-times", obj("name" to "Broccoli", "hidden" to false))
        assertEquals(7, joe.item("Broccoli").keepDays)
        assertEquals(HttpStatusCode.BadRequest, joe.put("/api/use-soon/keep-times") { jsonBody(obj("name" to "Broccoli", "days" to 0)) }.status)
    }

    @Test
    fun `other households can't see or change it`() = lekkerTest {
        val joe = signedIn()
        joe.buy("Broccoli", 5)
        val id = joe.item("Broccoli").id
        val invite = joe.postJson<Invite>("/api/household/invites")
        val sam = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        sam.postJson<MeResponse>("/api/households", mapOf("name" to "Sam's flat"))
        assertEquals(emptyList(), sam.names())
        assertEquals(HttpStatusCode.NotFound, sam.post("/api/use-soon/shopping/$id/used") { jsonBody(emptyMap<String, String>()) }.status)
        assertEquals(listOf("Broccoli"), joe.names())
    }
}
