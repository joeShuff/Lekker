package app.lekker.shopping

import app.lekker.auth.ctx
import app.lekker.core.longParam
import app.lekker.core.longQuery
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** Shopping lists: list, read (in walking order for a shop), add, change, delete, clear. */
fun Route.shoppingListRoutes(shopping: ShoppingService) {
    get("/api/shopping-lists") {
        call.respond(shopping.lists(call.ctx()))
    }

    post("/api/shopping-lists") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, shopping.createList(ctx, call.receive<ShoppingListInput>()))
    }

    get("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val shop = call.longQuery("shopId")
        call.respond(shopping.list(ctx, call.longParam(), shop))
    }

    patch("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(shopping.updateList(ctx, id, call.receive<ShoppingListInput>()))
    }

    delete("/api/shopping-lists/{id}") {
        shopping.deleteList(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/shopping-lists/{id}/clear-checked") {
        shopping.clearChecked(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}
