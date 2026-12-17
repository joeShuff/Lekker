package app.lekker.ingredients

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.recipes.RecipeIngredients
import app.lekker.shopping.ShoppingItems
import app.lekker.stock.StockItems
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.update

@Serializable
data class MergeRequest(val intoId: Long)

/** Folds one ingredient into another, e.g. "onions" into "Onion", everywhere it's used. */
fun Route.ingredientMergeRoutes(events: EventBus) {
    post("/api/ingredients/{id}/merge") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val req = call.receive<MergeRequest>()
        if (req.intoId == id) badRequest("Pick a different ingredient to merge into")
        val merged = db {
            val from = getIngredient(ctx.householdId, id)
            val into = getIngredient(ctx.householdId, req.intoId)
            RecipeIngredients.update({ RecipeIngredients.ingredientId eq id }) { it[ingredientId] = into.id }
            ShoppingItems.update({ (ShoppingItems.ingredientId eq id) and (ShoppingItems.householdId eq ctx.householdId) }) { it[ingredientId] = into.id }
            StockItems.update({ (StockItems.ingredientId eq id) and (StockItems.householdId eq ctx.householdId) }) { it[ingredientId] = into.id }
            if (into.categoryId == null && from.categoryId != null) {
                Ingredients.update({ Ingredients.id eq into.id }) { it[categoryId] = from.categoryId }
            }
            Ingredients.deleteWhere { (Ingredients.id eq id) and (Ingredients.householdId eq ctx.householdId) }
            getIngredient(ctx.householdId, into.id)
        }
        events.publish(ctx.householdId, "ingredients")
        events.publish(ctx.householdId, "recipes")
        events.publish(ctx.householdId, "shopping")
        call.respond(merged)
    }
}
