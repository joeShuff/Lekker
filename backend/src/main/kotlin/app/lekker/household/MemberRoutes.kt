package app.lekker.household

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.longParam
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post

/** People in the household the request is for: invites and removing members. */
fun Route.memberRoutes(events: EventBus) {
    post("/api/household/invites") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, db { createInvite(ctx.householdId, ctx.userId) })
    }

    delete("/api/household/members/{userId}") {
        val ctx = call.ctx()
        val target = call.longParam("userId")
        db { removeMember(ctx.householdId, ctx.userId, target) }
        events.publish(ctx.householdId, "household")
        call.respond(HttpStatusCode.NoContent)
    }
}
