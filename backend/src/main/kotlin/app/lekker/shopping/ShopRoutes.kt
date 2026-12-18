package app.lekker.shopping

import app.lekker.auth.ctx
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
fun Route.shopRoutes(shopping: ShoppingService) {
    get("/api/shops") {
        call.respond(shopping.shops(call.ctx()))
    }

    post("/api/shops") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, shopping.createShop(ctx, call.receive<ShopInput>()))
    }

    patch("/api/shops/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(shopping.renameShop(ctx, id, call.receive<ShopInput>()))
    }

    delete("/api/shops/{id}") {
        shopping.deleteShop(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/shops/{id}/forget-order") {
        shopping.forgetShopOrder(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
