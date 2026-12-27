package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.core.db
import app.lekker.history.householdEvents
import app.lekker.household.Invite
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.ItemChange
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import io.ktor.client.request.post
import kotlin.test.Test
import kotlin.test.assertEquals

class HouseholdEventsTest {
    @Test
    fun `recipes, lists, people and settings leave a line`() = lekkerTest {
        val joe = signedIn()
        val home = joe.getJson<MeResponse>("/api/me").currentHouseholdId!!
        val invite = joe.postJson<Invite>("/api/household/invites")
        val vita = signedIn("vita@example.com", "Vita", inviteCode = invite.code)

        fun soup(name: String, servings: Int, leeks: Int) =
            obj("name" to name, "servings" to servings, "ingredients" to listOf(mapOf("name" to "Leek", "amount" to leeks)))
        val soup = vita.postJson<RecipeDetail>("/api/recipes", soup("Soup", 2, 1))
        // Saving without changing anything isn't worth a line.
        joe.putJson<RecipeDetail>("/api/recipes/${soup.id}", soup("Soup", 2, 1))
        joe.putJson<RecipeDetail>("/api/recipes/${soup.id}", soup("Leek soup", 4, 3))
        // Sharing it again keeps the link, and stopping twice does nothing.
        repeat(2) { joe.post("/api/recipes/${soup.id}/share").ensureOk() }
        repeat(2) { joe.deleteOk("/api/recipes/${soup.id}/share") }

        val list = joe.getJson<List<ShoppingListSummary>>("/api/shopping-lists").first()
        val milk = joe.postJson<ShoppingItemDto>("/api/shopping-lists/${list.id}/items", obj("name" to "Milk"))
        joe.postJson<ShoppingItemDto>("/api/shopping-items/${milk.id}/check")
        repeat(2) { joe.post("/api/shopping-lists/${list.id}/clear-checked").ensureOk() }
        val party = joe.postJson<ShoppingListDetail>("/api/shopping-lists", mapOf("name" to "Party"))
        joe.patchJson<ShoppingListDetail>("/api/shopping-lists/${party.id}", mapOf("name" to "Birthday"))
        joe.deleteOk("/api/shopping-lists/${party.id}")

        joe.patchJson<Unit>("/api/household", obj("name" to "Home", "ovenScale" to "fan"))
        joe.deleteOk("/api/recipes/${soup.id}")
        joe.deleteOk("/api/household/members/${vita.getJson<MeResponse>("/api/me").id}")

        val events = db { householdEvents(home) }
        assertEquals(
            listOf(
                "member_removed Vita", "recipe_removed Leek soup", "settings_changed Home", "list_removed Birthday", "list_renamed Birthday",
                "list_added Party", "list_cleared ${list.name}", "recipe_unshared Leek soup", "recipe_shared Leek soup",
                "recipe_changed Leek soup", "recipe_added Soup", "member_joined Vita",
            ),
            events.map { "${it.kind} ${it.name}" },
        )
        val byKind = events.associateBy { it.kind }
        assertEquals("Vita", byKind.getValue("recipe_added").by)
        assertEquals(listOf(ItemChange("name", "Soup", "Leek soup")), byKind.getValue("recipe_changed").details.changes)
        assertEquals(listOf("servings", "ingredients"), byKind.getValue("recipe_changed").details.parts)
        assertEquals(listOf(ItemChange("ovenScale", "celsius", "fan")), byKind.getValue("settings_changed").details.changes)
        assertEquals(1, byKind.getValue("list_cleared").details.items)

        // Another household has its own.
        val other = joe.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere")).currentHouseholdId!!
        assertEquals(emptyList(), db { householdEvents(other) })
    }
}
