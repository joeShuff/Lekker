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

/** Items on a list: add, change, tick off, untick, delete, plus suggestions while typing. */
fun Route.shoppingItemRoutes(shopping: ShoppingService) {
    post("/api/shopping-lists/{id}/items") {
        val ctx = call.ctx()
        val listId = call.longParam()
        call.respond(HttpStatusCode.Created, shopping.addItem(ctx, listId, call.receive<ShoppingItemInput>()))
    }

    post("/api/shopping-lists/{id}/items/bulk") {
        val ctx = call.ctx()
        val listId = call.longParam()
        call.respond(HttpStatusCode.Created, AddedItems(shopping.addItems(ctx, listId, call.receive<BulkItems>().items)))
    }

    patch("/api/shopping-items/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(shopping.updateItem(ctx, id, call.receive<ShoppingItemPatch>()))
    }

    post("/api/shopping-items/{id}/check") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = runCatching { call.receive<CheckRequest>() }.getOrDefault(CheckRequest())
        call.respond(shopping.setChecked(ctx, listOf(id), checked = true, req.shopId, req.learnOrder).single())
    }

    post("/api/shopping-items/{id}/uncheck") {
        val ctx = call.ctx()
        call.respond(shopping.setChecked(ctx, listOf(call.longParam()), checked = false).single())
    }

    get("/api/shopping-items/{id}/history") {
        call.respond(shopping.itemHistory(call.ctx(), call.longParam()))
    }

    get("/api/shopping-history") {
        call.respond(shopping.history(call.ctx()))
    }

    post("/api/shopping-history/{id}/undo") {
        shopping.undo(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    delete("/api/shopping-items/{id}") {
        shopping.deleteItem(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/shopping-suggestions") {
        call.respond(shopping.suggestions(call.ctx()))
    }

    get("/api/shopping-tags") {
        call.respond(shopping.tags(call.ctx()))
    }
}
