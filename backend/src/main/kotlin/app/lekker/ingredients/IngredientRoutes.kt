package app.lekker.ingredients

import app.lekker.auth.ctx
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
fun Route.ingredientRoutes(ingredients: IngredientService) {
    get("/api/ingredients") {
        call.respond(ingredients.list(call.ctx()))
    }

    get("/api/ingredients/{id}") {
        call.respond(ingredients.get(call.ctx(), call.longParam()))
    }

    post("/api/ingredients") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, ingredients.create(ctx, call.receive<IngredientInput>()))
    }

    put("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(ingredients.update(ctx, id, call.receive<IngredientInput>()))
    }

    delete("/api/ingredients/{id}") {
        ingredients.delete(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
