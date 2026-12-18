package app.lekker.recipes

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.longParam
import app.lekker.ingredients.INGREDIENTS
import app.lekker.ingredients.IngredientUsage
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** The recipe book: list, read, add, change, delete. */
fun Route.recipeRoutes(events: EventBus) {
    IngredientUsage.register(RECIPES) { recipeIngredientUsage(it) }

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
        val id = call.longParam()
        call.respond(db { getRecipe(ctx.householdId, id) })
    }

    post("/api/recipes") {
        val ctx = call.ctx()
        val input = call.receive<RecipeInput>()
        val recipe = db {
            val id = saveRecipe(ctx.householdId, ctx.userId, input)
            getRecipe(ctx.householdId, id)
        }
        events.publish(ctx.householdId, RECIPES, recipe.id)
        events.publish(ctx.householdId, INGREDIENTS)
        call.respond(HttpStatusCode.Created, recipe)
    }

    put("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val input = call.receive<RecipeInput>()
        val recipe = db {
            saveRecipe(ctx.householdId, ctx.userId, input, id)
            getRecipe(ctx.householdId, id)
        }
        events.publish(ctx.householdId, RECIPES, id)
        events.publish(ctx.householdId, INGREDIENTS)
        call.respond(recipe)
    }

    delete("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteRecipe(ctx.householdId, id) }
        events.publish(ctx.householdId, RECIPES, id)
        events.publish(ctx.householdId, INGREDIENTS)
        call.respond(HttpStatusCode.NoContent)
    }
}
