package app.lekker.plan

import app.lekker.auth.ctx
import app.lekker.auth.tokenOrSessionCtx
import app.lekker.core.badRequest
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** The planned meals between two dates, and what to buy for them. */
fun Route.mealPlanRoutes(plan: MealPlanService) {
    get("/api/meal-plan") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        call.respond(plan.meals(ctx, from, to))
    }

    // For Home Assistant: send an API key from Settings as Authorization: Bearer <key>.
    get("/api/meal-plan/day") {
        val ctx = call.tokenOrSessionCtx()
        val date = parseDate(call.request.queryParameters["date"])
        val meal = plan.dayMeal(ctx, date, call.request.queryParameters["slot"] ?: "dinner")
        // A full address, so a phone can load the photo in a notification: the same one Home Assistant called.
        val o = call.request.origin
        val port = if ((o.scheme == "http" && o.serverPort == 80) || (o.scheme == "https" && o.serverPort == 443)) "" else ":${o.serverPort}"
        call.respond(meal.copy(imageUrl = meal.imageUrl?.let { "${o.scheme}://${o.serverHost}$port$it" }))
    }

    get("/api/meal-plan/ingredients") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        call.respond(plan.ingredients(ctx, from, to))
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
}
