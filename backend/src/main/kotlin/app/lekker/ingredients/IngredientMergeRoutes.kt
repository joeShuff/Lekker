package app.lekker.ingredients

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.longParam
import app.lekker.recipes.RECIPES
import app.lekker.shopping.SHOPPING
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

/** Merging duplicate ingredients, e.g. "onions" into "Onion". */
fun Route.ingredientMergeRoutes(events: EventBus) {
    post("/api/ingredients/{id}/merge") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = call.receive<MergeRequest>()
        val merged = db { mergeIngredient(ctx.householdId, id, req.intoId) }
        events.publish(ctx.householdId, INGREDIENTS)
        events.publish(ctx.householdId, RECIPES)
        events.publish(ctx.householdId, SHOPPING)
        call.respond(merged)
    }
}
