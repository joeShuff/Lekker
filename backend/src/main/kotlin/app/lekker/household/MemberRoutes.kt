package app.lekker.household

import app.lekker.auth.ctx
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post

/** People in the current household: invites and removing members. */
fun Route.memberRoutes(households: HouseholdService) {
    post("/api/household/invites") {
        call.respond(HttpStatusCode.Created, households.invite(call.ctx()))
    }

    delete("/api/household/members/{userId}") {
        households.removeMember(call.ctx(), call.longParam("userId"))
        call.respond(HttpStatusCode.NoContent)
    }
}
