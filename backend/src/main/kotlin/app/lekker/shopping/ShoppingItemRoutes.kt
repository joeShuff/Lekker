package app.lekker.shopping

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.db
import app.lekker.core.longParam
import app.lekker.ingredients.INGREDIENTS
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** Items on a list: add, change, tick off, untick, delete, plus suggestions while typing. */
fun Route.shoppingItemRoutes(events: EventBus) {
    post("/api/shopping-lists/{id}/items") {
        val ctx = call.ctx()
        val listId = call.longParam()
        val input = call.receive<ShoppingItemInput>()
        val item = db { getItem(ctx.householdId, addItem(ctx.householdId, ctx.userId, listId, input)) }
        events.publish(ctx.householdId, SHOPPING, item.id)
        call.respond(HttpStatusCode.Created, item)
    }

    post("/api/shopping-lists/{id}/items/bulk") {
        val ctx = call.ctx()
        val listId = call.longParam()
        val input = call.receive<BulkItems>()
        val items = db {
            val ids = input.items.map { addItem(ctx.householdId, ctx.userId, listId, it) }.distinct()
            ids.map { getItem(ctx.householdId, it) }
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.Created, AddedItems(items))
    }

    patch("/api/shopping-items/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val patch = call.receive<ShoppingItemPatch>()
        val item = db {
            patchItem(ctx.householdId, id, patch)
            getItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, SHOPPING, id)
        // Filing a linked item under an aisle also files the ingredient there.
        if (patch.categoryId != null && item.ingredientId != null) events.publish(ctx.householdId, INGREDIENTS)
        call.respond(item)
    }

    post("/api/shopping-items/{id}/check") {
        val ctx = call.ctx()
        val id = call.longParam()
        val req = runCatching { call.receive<CheckRequest>() }.getOrDefault(CheckRequest())
        val item = db {
            checkItem(ctx.householdId, ctx.userId, id, req.shopId)
            getItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, SHOPPING, id)
        call.respond(item)
    }

    post("/api/shopping-items/{id}/uncheck") {
        val ctx = call.ctx()
        val id = call.longParam()
        val item = db {
            uncheckItem(ctx.householdId, id)
            getItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, SHOPPING, id)
        call.respond(item)
    }

    delete("/api/shopping-items/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteItem(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING, id)
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/shopping-suggestions") {
        val ctx = call.ctx()
        call.respond(db { suggestions(ctx.householdId) })
    }

    get("/api/shopping-tags") {
        val ctx = call.ctx()
        call.respond(db { shoppingTags(ctx.householdId) })
    }
}
