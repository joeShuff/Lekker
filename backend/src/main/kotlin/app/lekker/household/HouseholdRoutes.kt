package app.lekker.household

import app.lekker.auth.ctx
import app.lekker.auth.loadMe
import app.lekker.auth.user
import app.lekker.core.EventBus
import app.lekker.core.db
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** The signed-in user's households: start one or join with an invite. Which one a request is for comes from the client. */
fun Route.householdRoutes(events: EventBus) {
    post("/api/households") {
        val user = call.user()
        val req = call.receive<CreateHouseholdRequest>()
        val joined = db {
            val id = createHousehold(user.id, req.name)
            JoinedHousehold(id, loadMe(user.id))
        }
        call.respond(HttpStatusCode.Created, joined)
    }

    post("/api/households/join") {
        val user = call.user()
        val req = call.receive<JoinHouseholdRequest>()
        val joined = db {
            val id = redeemInvite(req.code, user.id)
            JoinedHousehold(id, loadMe(user.id))
        }
        events.publish(joined.householdId, "household")
        call.respond(joined)
    }

    get("/api/household") {
        val ctx = call.ctx()
        call.respond(db { householdDetail(ctx.householdId) })
    }

    patch("/api/household") {
        val ctx = call.ctx()
        val req = call.receive<UpdateHouseholdRequest>()
        val detail = db {
            updateHousehold(ctx.householdId, req)
            householdDetail(ctx.householdId)
        }
        events.publish(ctx.householdId, "household")
        call.respond(detail)
    }

}
