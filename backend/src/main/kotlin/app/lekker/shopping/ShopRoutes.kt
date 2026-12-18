package app.lekker.shopping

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

const val SHOPPING = "shopping"

/** Shops, each with its own learned walking order. */
fun Route.shopRoutes(events: EventBus) {
    get("/api/shops") {
        val ctx = call.ctx()
        call.respond(db { listShops(ctx.householdId) })
    }

    post("/api/shops") {
        val ctx = call.ctx()
        val input = call.receive<ShopInput>()
        val shops = db {
            createShop(ctx.householdId, input)
            listShops(ctx.householdId)
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.Created, shops)
    }

    patch("/api/shops/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val input = call.receive<ShopInput>()
        val shops = db {
            renameShop(ctx.householdId, id, input)
            listShops(ctx.householdId)
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(shops)
    }

    delete("/api/shops/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteShop(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/shops/{id}/forget-order") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { forgetShopOrder(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }
}
