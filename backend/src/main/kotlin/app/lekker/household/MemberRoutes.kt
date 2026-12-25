package app.lekker.household

import app.lekker.auth.sessionCtx
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post

/** People in the current household: invites and removing members. */
fun Route.memberRoutes(households: HouseholdService) {
    post("/api/household/invites") {
        val ctx = call.sessionCtx()
        val req = runCatching { call.receive<InviteRequest>() }.getOrDefault(InviteRequest())
        call.respond(HttpStatusCode.Created, households.invite(ctx, req))
    }

    delete("/api/household/members/{userId}") {
        households.removeMember(call.sessionCtx(), call.longParam("userId"))
        call.respond(HttpStatusCode.NoContent)
    }
}
