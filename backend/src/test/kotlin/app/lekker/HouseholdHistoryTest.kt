package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.history.HistoryArea
import app.lekker.history.HistoryEntry
import app.lekker.household.Invite
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.ItemChange
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HouseholdHistoryTest {
    private suspend fun HttpClient.meal(vararg fields: Pair<String, Any?>) = postJson<MealDto>("/api/meal-plan", obj(*fields))
    private suspend fun HttpClient.history() = getJson<List<HistoryEntry>>("/api/household/history")

    @Test
    fun `the household's history has everything in it`() = lekkerTest {
        val joe = signedIn()
        val list = joe.getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()
        val invite = joe.postJson<Invite>("/api/household/invites")
        val vita = signedIn("vita@example.com", "Vita", inviteCode = invite.code)
        val soup = vita.postJson<RecipeDetail>("/api/recipes", obj("name" to "Soup", "servings" to 2, "ingredients" to listOf(mapOf("name" to "Leek", "amount" to 1))))
        val same = obj("name" to "Soup", "servings" to 2, "ingredients" to listOf(mapOf("name" to "Leek", "amount" to 1)))
        joe.putJson<RecipeDetail>("/api/recipes/${soup.id}", same)
        joe.putJson<RecipeDetail>("/api/recipes/${soup.id}", obj("name" to "Leek soup", "servings" to 4, "ingredients" to listOf(mapOf("name" to "Leek", "amount" to 3))))
        joe.meal("date" to "2026-12-21", "recipeId" to soup.id)
        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "Milk"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${milk.id}/check")
        joe.post("/api/shopping-lists/${list.id}/clear-checked").ensureOk()
        val party = joe.postJson<ShoppingListDetail>("/api/shopping-lists", mapOf("name" to "Party"))
        joe.patchJson<ShoppingListDetail>("/api/shopping-lists/${party.id}", mapOf("name" to "Birthday"))
        joe.deleteOk("/api/shopping-lists/${party.id}")
        joe.postJson<StockItemDto>("/api/stock", obj("locationId" to joe.getJson<List<LocationDto>>("/api/storage").first().id, "name" to "Peas"))
        joe.patchJson<Unit>("/api/household", obj("name" to "Home", "ovenScale" to "fan"))
        joe.deleteOk("/api/recipes/${soup.id}")
        val vitaId = vita.getJson<MeResponse>("/api/me").id
        joe.deleteOk("/api/household/members/$vitaId")

        val history = joe.history()
        assertEquals(
            listOf(
                "member_removed Vita", "recipe_removed Leek soup", "settings_changed Home", "added Peas",
                "list_removed Birthday", "list_renamed Birthday", "list_added Party", "list_cleared ${list.name}",
                "ticked Milk", "added Milk", "added Leek soup", "recipe_changed Leek soup", "recipe_added Soup", "member_joined Vita",
            ),
            history.map { e ->
                e.meal?.let { "${it.kind} ${it.title}" } ?: e.item?.let { "${it.kind} ${it.name}" } ?: e.stock?.let { "${it.kind} ${it.name}" } ?: e.event!!.let { "${it.kind} ${it.name}" }
            },
        )
        assertEquals(HistoryArea.entries.toSet(), history.map { it.area }.toSet())
        val events = history.mapNotNull { it.event }.associateBy { it.kind }
        assertEquals("Vita", events.getValue("recipe_added").by)
        assertEquals(listOf("servings", "ingredients"), events.getValue("recipe_changed").details.parts)
        assertEquals(listOf(ItemChange("ovenScale", "celsius", "fan")), events.getValue("settings_changed").details.changes)
        assertEquals(1, events.getValue("list_cleared").details.items)
        assertTrue(history.first { it.meal != null }.meal!!.canUndo)

        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(emptyList(), joe.history())
    }
}
