package app.lekker.ingredients

import app.lekker.auth.ctx
import app.lekker.core.longParam
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

/** Merging duplicate ingredients, e.g. "onions" into "Onion". */
fun Route.ingredientMergeRoutes(ingredients: IngredientService) {
    post("/api/ingredients/{id}/merge") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(ingredients.merge(ctx, id, call.receive<MergeRequest>().intoId))
    }
}
