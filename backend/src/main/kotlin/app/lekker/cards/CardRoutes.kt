package app.lekker.cards

import app.lekker.auth.ctx
import app.lekker.core.longParam
import app.lekker.photos.receivePhoto
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

fun Route.cardRoutes(cards: CardService) {
    get("/api/loyalty-cards") {
        call.respond(cards.list(call.ctx()))
    }

    post("/api/loyalty-cards") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, cards.add(ctx, call.receive<LoyaltyCardInput>()))
    }

    post("/api/loyalty-cards/scan") {
        call.ctx()
        call.respond(cards.scan(call.receivePhoto().first))
    }

    put("/api/loyalty-cards/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(cards.update(ctx, id, call.receive<LoyaltyCardInput>()))
    }

    delete("/api/loyalty-cards/{id}") {
        cards.delete(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
