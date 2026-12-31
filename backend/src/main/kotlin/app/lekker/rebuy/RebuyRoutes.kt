package app.lekker.rebuy

import app.lekker.auth.ctx
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** What's probably due to be bought again. */
fun Route.rebuyRoutes(rebuy: RebuyService) {
    get("/api/rebuy") {
        call.respond(rebuy.list(call.ctx()))
    }

    post("/api/rebuy/snooze") {
        rebuy.snooze(call.ctx(), call.receive<RebuySnooze>())
        call.respond(HttpStatusCode.NoContent)
    }

    put("/api/rebuy/hidden") {
        rebuy.setHidden(call.ctx(), call.receive<RebuyHidden>())
        call.respond(HttpStatusCode.NoContent)
    }
}
