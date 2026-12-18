package app.lekker.recipes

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

/** The recipe book: list, read, add, change, delete. */
fun Route.recipeRoutes(recipes: RecipeService) {
    get("/api/recipes") {
        call.respond(recipes.list(call.ctx()))
    }

    get("/api/recipe-tags") {
        call.respond(recipes.tags(call.ctx()))
    }

    get("/api/recipes/{id}") {
        call.respond(recipes.get(call.ctx(), call.longParam()))
    }

    post("/api/recipes") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, recipes.create(ctx, call.receive<RecipeInput>()))
    }

    put("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(recipes.update(ctx, id, call.receive<RecipeInput>()))
    }

    delete("/api/recipes/{id}") {
        recipes.delete(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
