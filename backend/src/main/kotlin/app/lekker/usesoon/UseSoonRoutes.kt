package app.lekker.usesoon

import app.lekker.auth.ctx
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** What to eat first. {source} is "shopping" for something bought, or "stock" for a batch in the fridge. */
fun Route.useSoonRoutes(useSoon: UseSoonService) {
    get("/api/use-soon") {
        call.respond(useSoon.list(call.ctx()))
    }

    post("/api/use-soon/{source}/{id}/used") {
        useSoon.used(call.ctx(), call.source(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/use-soon/{source}/{id}/snooze") {
        useSoon.snooze(call.ctx(), call.source(), call.longParam(), call.receive<SnoozeRequest>())
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/use-soon/{source}/{id}/freeze") {
        useSoon.freeze(call.ctx(), call.source(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    put("/api/use-soon/keep-times") {
        useSoon.setKeepTime(call.ctx(), call.receive<KeepInput>())
        call.respond(HttpStatusCode.NoContent)
    }
}

private fun RoutingCall.source() = parameters["source"].orEmpty()
