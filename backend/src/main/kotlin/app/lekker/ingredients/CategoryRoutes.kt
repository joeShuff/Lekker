package app.lekker.ingredients

import app.lekker.auth.ctx
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** Aisles ("categories"): the groups a shopping list is sorted into, in walking order. */
fun Route.categoryRoutes(ingredients: IngredientService) {
    get("/api/categories") {
        call.respond(ingredients.categories(call.ctx()))
    }

    post("/api/categories") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, ingredients.createCategory(ctx, call.receive<CategoryInput>()))
    }

    patch("/api/categories/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(ingredients.renameCategory(ctx, id, call.receive<CategoryInput>()))
    }

    put("/api/categories/order") {
        val ctx = call.ctx()
        call.respond(ingredients.reorderCategories(ctx, call.receive<CategoryOrder>().ids))
    }

    delete("/api/categories/{id}") {
        ingredients.deleteCategory(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
