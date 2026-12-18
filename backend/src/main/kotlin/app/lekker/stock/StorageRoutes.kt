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

/** Places food is kept: freezers, fridges, cupboards. */
fun Route.storageRoutes(stock: StockService) {
    get("/api/storage") {
        call.respond(stock.locations(call.ctx()))
    }

    post("/api/storage") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, stock.createLocation(ctx, call.receive<LocationInput>()))
    }

    patch("/api/storage/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(stock.updateLocation(ctx, id, call.receive<LocationInput>()))
    }

    delete("/api/storage/{id}") {
        stock.deleteLocation(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
