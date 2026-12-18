package app.lekker.plan

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.longParam
import app.lekker.stock.STOCK
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** The week's meals, and what to buy for them. */
fun Route.mealPlanRoutes(events: EventBus) {
    get("/api/meal-plan") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        checkRange(from, to)
        call.respond(db { meals(ctx.householdId, from, to) })
    }

    get("/api/meal-plan/ingredients") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        call.respond(db { plannedIngredients(ctx.householdId, from, to) })
    }

    post("/api/meal-plan") {
        val ctx = call.ctx()
        val input = call.receive<MealInput>()
        val meal = db { meal(ctx.householdId, addMeal(ctx.householdId, ctx.userId, input)) }
        events.publish(ctx.householdId, PLAN, meal.id)
        call.respond(HttpStatusCode.Created, meal)
    }

    patch("/api/meal-plan/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val patch = call.receive<MealPatch>()
        val meal = db {
            updateMeal(ctx.householdId, id, patch)
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        call.respond(meal)
    }

    post("/api/meal-plan/{id}/done") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = runCatching { call.receive<DoneRequest>() }.getOrDefault(DoneRequest())
        val (meal, usedStock) = db {
            val used = markDone(ctx.householdId, ctx.userId, id, req)
            meal(ctx.householdId, id) to used
        }
        events.publish(ctx.householdId, PLAN, id)
        if (usedStock) events.publish(ctx.householdId, STOCK)
        call.respond(meal)
    }

    delete("/api/meal-plan/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteMeal(ctx.householdId, id) }
        events.publish(ctx.householdId, PLAN, id)
        call.respond(HttpStatusCode.NoContent)
    }
}
