package app.lekker.plan

import app.lekker.auth.ctx
import app.lekker.core.badRequest
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** Ids from a query parameter such as `meals=3,5`, or null without one. */
fun ApplicationCall.ids(name: String): Set<Long>? =
    request.queryParameters[name]?.split(",")?.filter { it.isNotBlank() }
        ?.map { it.trim().toLongOrNull() ?: badRequest("${name.replaceFirstChar(Char::uppercase)} must be numbers") }?.toSet()

/** The planned meals between two dates, and what to buy for them. */
fun Route.mealPlanRoutes(plan: MealPlanService) {
    get("/api/meal-plan") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        call.respond(plan.meals(ctx, from, to))
    }

    get("/api/meal-plan/ingredients") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        // Optional: only shop for these planned meals, e.g. meals=3,5, and make what comes from these recipes, e.g. make=8.
        call.respond(plan.ingredients(ctx, from, to, call.ids("meals"), call.ids("make").orEmpty()))
    }

    get("/api/meal-plan/recipe-ingredients") {
        val ctx = call.ctx()
        val recipeId = call.request.queryParameters["recipeId"]?.toLongOrNull() ?: badRequest("Which recipe?")
        val servings = call.request.queryParameters["servings"]?.let { it.toIntOrNull() ?: badRequest("Servings must be a whole number") }
        call.respond(plan.recipeIngredients(ctx, recipeId, servings, call.ids("make").orEmpty()))
    }

    get("/api/meal-plan/history") {
        val ctx = call.ctx()
        val recipeId = call.request.queryParameters["recipeId"]?.toLongOrNull() ?: badRequest("Which recipe?")
        call.respond(plan.history(ctx, recipeId))
    }

    get("/api/meal-plan/last-eaten") {
        call.respond(plan.lastEaten(call.ctx()))
    }

    post("/api/meal-plan") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, plan.add(ctx, call.receive<MealInput>()))
    }

    post("/api/meal-plan/suggest") {
        call.respond(plan.suggest(call.ctx(), call.receive<SuggestRequest>()))
    }

    post("/api/meal-plan/bulk") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, plan.addAll(ctx, call.receive<MealsInput>()))
    }

    patch("/api/meal-plan/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(plan.update(ctx, id, call.receive<MealPatch>()))
    }

    post("/api/meal-plan/{id}/move") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(plan.move(ctx, id, call.receive<MoveRequest>()))
    }

    post("/api/meal-plan/{id}/done") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = runCatching { call.receive<DoneRequest>() }.getOrDefault(DoneRequest())
        call.respond(plan.done(ctx, id, req))
    }

    delete("/api/meal-plan/{id}") {
        plan.delete(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    // A menu on the plan: its dishes change together.
    get("/api/meal-plan/menu-days") {
        call.respond(plan.menuDays(call.ctx()))
    }

    patch("/api/meal-plan/menus/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(plan.updateMenu(ctx, id, call.receive<PlannedMenuPatch>()))
    }

    post("/api/meal-plan/menus/{id}/move") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(plan.moveMenu(ctx, id, call.receive<MoveRequest>()))
    }

    post("/api/meal-plan/menus/{id}/done") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(plan.menuDone(ctx, id, call.receive<DoneRequest>()))
    }

    delete("/api/meal-plan/menus/{id}") {
        plan.deleteMenu(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
