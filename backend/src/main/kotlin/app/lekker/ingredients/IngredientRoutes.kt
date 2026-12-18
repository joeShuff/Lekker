package app.lekker.ingredients

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** The household's ingredient library: list, read, add, change, delete. */
fun Route.ingredientRoutes(events: EventBus) {
    get("/api/ingredients") {
        val ctx = call.ctx()
        call.respond(db { listIngredients(ctx.householdId) })
    }

    get("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(db { getIngredient(ctx.householdId, id) })
    }

    post("/api/ingredients") {
        val ctx = call.ctx()
        val input = call.receive<IngredientInput>()
        val created = db { getIngredient(ctx.householdId, createIngredient(ctx.householdId, input)) }
        events.publish(ctx.householdId, INGREDIENTS, created.id)
        call.respond(HttpStatusCode.Created, created)
    }

    put("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val input = call.receive<IngredientInput>()
        val updated = db {
            updateIngredient(ctx.householdId, id, input)
            getIngredient(ctx.householdId, id)
        }
        events.publish(ctx.householdId, INGREDIENTS, id)
        call.respond(updated)
    }

    delete("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteIngredient(ctx.householdId, id) }
        events.publish(ctx.householdId, INGREDIENTS, id)
        call.respond(HttpStatusCode.NoContent)
    }
}
