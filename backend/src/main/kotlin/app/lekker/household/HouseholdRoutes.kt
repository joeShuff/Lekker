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
import io.ktor.server.routing.put

/** The signed-in user's households: start one, switch between them, join with an invite. */
fun Route.householdRoutes(events: EventBus) {
    post("/api/households") {
        val user = call.user()
        val req = call.receive<CreateHouseholdRequest>()
        val me = db {
            createHousehold(user.id, req.name)
            loadMe(user.id)
        }
        call.respond(HttpStatusCode.Created, me)
    }

    put("/api/households/current") {
        val user = call.user()
        val req = call.receive<SwitchHouseholdRequest>()
        val me = db {
            switchHousehold(user.id, req.householdId)
            loadMe(user.id)
        }
        call.respond(me)
    }

    post("/api/households/join") {
        val user = call.user()
        val req = call.receive<JoinHouseholdRequest>()
        val (householdId, me) = db { redeemInvite(req.code, user.id) to loadMe(user.id) }
        events.publish(householdId, "household")
        call.respond(me)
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
