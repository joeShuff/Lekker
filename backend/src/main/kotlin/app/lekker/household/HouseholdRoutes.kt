package app.lekker.household

import app.lekker.auth.ctx
import app.lekker.auth.sessionCtx
import app.lekker.auth.user
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** The signed-in user's households: start one, switch between them, join with an invite. */
fun Route.householdRoutes(households: HouseholdService) {
    post("/api/households") {
        val user = call.user()
        call.respond(HttpStatusCode.Created, households.create(user.id, call.receive<CreateHouseholdRequest>().name))
    }

    put("/api/households/current") {
        val user = call.user()
        call.respond(households.switch(user.id, call.receive<SwitchHouseholdRequest>().householdId))
    }

    post("/api/households/join") {
        val user = call.user()
        call.respond(households.join(user.id, call.receive<JoinHouseholdRequest>().code))
    }

    get("/api/household") {
        call.respond(households.detail(call.ctx()))
    }

    patch("/api/household") {
        val ctx = call.sessionCtx()
        call.respond(households.update(ctx, call.receive<UpdateHouseholdRequest>()))
    }
}
