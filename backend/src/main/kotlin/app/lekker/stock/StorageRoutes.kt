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

/** Places food is kept: freezers, fridges, cupboards. */
fun Route.storageRoutes(events: EventBus) {
    get("/api/storage") {
        val ctx = call.ctx()
        call.respond(db { listLocations(ctx.householdId) })
    }

    post("/api/storage") {
        val ctx = call.ctx()
        val input = call.receive<LocationInput>()
        val list = db {
            createLocation(ctx.householdId, input)
            listLocations(ctx.householdId)
        }
        events.publish(ctx.householdId, STOCK)
        call.respond(HttpStatusCode.Created, list)
    }

    patch("/api/storage/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val input = call.receive<LocationInput>()
        val list = db {
            updateLocation(ctx.householdId, id, input)
            listLocations(ctx.householdId)
        }
        events.publish(ctx.householdId, STOCK)
        call.respond(list)
    }

    delete("/api/storage/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteLocation(ctx.householdId, id) }
        events.publish(ctx.householdId, STOCK)
        call.respond(HttpStatusCode.NoContent)
    }
}
