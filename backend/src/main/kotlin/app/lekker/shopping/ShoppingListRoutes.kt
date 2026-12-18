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

/** Shopping lists: list, read (in walking order for a shop), add, change, delete, clear. */
fun Route.shoppingListRoutes(events: EventBus) {
    get("/api/shopping-lists") {
        val ctx = call.ctx()
        call.respond(db { listSummaries(ctx.householdId) })
    }

    post("/api/shopping-lists") {
        val ctx = call.ctx()
        val input = call.receive<ShoppingListInput>()
        val detail = db { listDetail(ctx.householdId, createList(ctx.householdId, input), null) }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.Created, detail)
    }

    get("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val shop = call.request.queryParameters["shopId"]?.toLongOrNull()
        call.respond(db { listDetail(ctx.householdId, id, shop) })
    }

    patch("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val input = call.receive<ShoppingListInput>()
        val detail = db {
            updateList(ctx.householdId, id, input)
            listDetail(ctx.householdId, id, null)
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(detail)
    }

    delete("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteList(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/shopping-lists/{id}/clear-checked") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { clearChecked(ctx.householdId, id) }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }
}
