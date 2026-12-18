package app.lekker.stock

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

/** What's in the freezer, fridge and cupboard: add, change, use, throw away, history. */
fun Route.stockRoutes(stock: StockService) {
    get("/api/stock") {
        val ctx = call.ctx()
        val location = call.request.queryParameters["locationId"]?.toLongOrNull()
        val recipe = call.request.queryParameters["recipeId"]?.toLongOrNull()
        call.respond(stock.items(ctx, location, recipe))
    }

    post("/api/stock") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, stock.add(ctx, call.receive<StockInput>()))
    }

    patch("/api/stock/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(stock.update(ctx, id, call.receive<StockPatch>()))
    }

    post("/api/stock/{id}/use") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = runCatching { call.receive<UseRequest>() }.getOrDefault(UseRequest())
        stock.use(ctx, id, req.quantity)
        call.respond(HttpStatusCode.NoContent)
    }

    delete("/api/stock/{id}") {
        stock.discard(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/stock/history") {
        call.respond(stock.history(call.ctx()))
    }
}
