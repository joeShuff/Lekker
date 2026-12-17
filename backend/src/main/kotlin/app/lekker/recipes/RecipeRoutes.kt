package app.lekker.recipes

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.ingredients.IngredientUsage
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere

fun Route.recipeRoutes(events: EventBus) {
    IngredientUsage.register("recipes") { recipeIngredientUsage(it) }

    get("/api/recipes") {
        val ctx = call.ctx()
        call.respond(db { listRecipes(ctx.householdId) })
    }

    get("/api/recipe-tags") {
        val ctx = call.ctx()
        call.respond(db { recipeTags(ctx.householdId) })
    }

    get("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        call.respond(db { getRecipe(ctx.householdId, id) })
    }

    post("/api/recipes") {
        val ctx = call.ctx()
        val input = call.receive<RecipeInput>()
        val recipe = db {
            val id = saveRecipe(ctx.householdId, ctx.userId, input)
            getRecipe(ctx.householdId, id)
        }
        events.publish(ctx.householdId, "recipes", recipe.id)
        events.publish(ctx.householdId, "ingredients")
        call.respond(HttpStatusCode.Created, recipe)
    }

    put("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val input = call.receive<RecipeInput>()
        val recipe = db {
            saveRecipe(ctx.householdId, ctx.userId, input, id)
            getRecipe(ctx.householdId, id)
        }
        events.publish(ctx.householdId, "recipes", id)
        events.publish(ctx.householdId, "ingredients")
        call.respond(recipe)
    }

    delete("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val n = db { Recipes.deleteWhere { (Recipes.id eq id) and (Recipes.householdId eq ctx.householdId) } }
        if (n == 0) notFound()
        events.publish(ctx.householdId, "recipes", id)
        events.publish(ctx.householdId, "ingredients")
        call.respond(HttpStatusCode.NoContent)
    }
}
