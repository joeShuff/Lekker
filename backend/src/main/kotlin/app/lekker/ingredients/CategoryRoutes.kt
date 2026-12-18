package app.lekker.ingredients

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
import io.ktor.server.routing.put

/** Aisles ("categories"): the groups a shopping list is sorted into, in walking order. */
fun Route.categoryRoutes(events: EventBus) {
    get("/api/categories") {
        val ctx = call.ctx()
        call.respond(db { listCategories(ctx.householdId) })
    }

    post("/api/categories") {
        val ctx = call.ctx()
        val input = call.receive<CategoryInput>()
        val list = db {
            createCategory(ctx.householdId, input)
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, CATEGORIES)
        call.respond(HttpStatusCode.Created, list)
    }

    patch("/api/categories/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        val input = call.receive<CategoryInput>()
        val list = db {
            renameCategory(ctx.householdId, id, input)
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, CATEGORIES)
        call.respond(list)
    }

    put("/api/categories/order") {
        val ctx = call.ctx()
        val order = call.receive<CategoryOrder>()
        val list = db {
            reorderCategories(ctx.householdId, order.ids)
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, CATEGORIES)
        call.respond(list)
    }

    delete("/api/categories/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        db { deleteCategory(ctx.householdId, id) }
        events.publish(ctx.householdId, CATEGORIES)
        events.publish(ctx.householdId, INGREDIENTS)
        call.respond(HttpStatusCode.NoContent)
    }
}
