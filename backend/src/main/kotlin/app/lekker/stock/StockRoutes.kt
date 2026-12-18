package app.lekker.stock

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
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** What's in the freezer, fridge and cupboard: add, change, use, throw away, history. */
fun Route.stockRoutes(events: EventBus) {
    get("/api/stock") {
        val ctx = call.ctx()
        val location = call.request.queryParameters["locationId"]?.toLongOrNull()
        val recipe = call.request.queryParameters["recipeId"]?.toLongOrNull()
        call.respond(db { findStock(ctx.householdId, location, recipe) })
    }

    post("/api/stock") {
        val ctx = call.ctx()
        val input = call.receive<StockInput>()
        val item = db { getStockItem(ctx.householdId, addStock(ctx.householdId, ctx.userId, input)) }
        events.publish(ctx.householdId, STOCK, item.id)
        call.respond(HttpStatusCode.Created, item)
    }

    patch("/api/stock/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val patch = call.receive<StockPatch>()
        val item = db {
            updateStock(ctx.householdId, ctx.userId, id, patch)
            getStockItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, STOCK, id)
        call.respond(item)
    }

    post("/api/stock/{id}/use") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = runCatching { call.receive<UseRequest>() }.getOrDefault(UseRequest())
        db { useStock(ctx.householdId, ctx.userId, id, req.quantity) }
        events.publish(ctx.householdId, STOCK, id)
        call.respond(HttpStatusCode.NoContent)
    }

    delete("/api/stock/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { discardStock(ctx.householdId, ctx.userId, id) }
        events.publish(ctx.householdId, STOCK, id)
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/stock/history") {
        val ctx = call.ctx()
        call.respond(db { stockHistory(ctx.householdId) })
    }
}
