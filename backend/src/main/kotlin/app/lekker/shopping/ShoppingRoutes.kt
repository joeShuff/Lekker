package app.lekker.shopping

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.core.now
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.update

const val SHOPPING = "shopping"

@Serializable
data class AddedItems(val items: List<ShoppingItemDto>)

/** Every household starts with one list. */
fun JdbcTransaction.seedShopping(householdId: Long) {
    ShoppingLists.insert {
        it[ShoppingLists.householdId] = householdId
        it[name] = "Shopping"
        it[position] = 0
        it[createdAt] = now()
    }
    seedCommonItems(householdId)
}

fun Route.shoppingRoutes(events: EventBus) {
    fun pathId(name: String, call: io.ktor.server.application.ApplicationCall) =
        call.parameters[name]?.toLongOrNull() ?: notFound()

    // Shops
    get("/api/shops") {
        val ctx = call.ctx()
        call.respond(db { listShops(ctx.householdId) })
    }
    post("/api/shops") {
        val ctx = call.ctx()
        val input = call.receive<ShopInput>()
        if (input.name.isBlank()) badRequest("Give the shop a name")
        val shops = db {
            Shops.insert {
                it[householdId] = ctx.householdId
                it[name] = input.name.trim()
                it[createdAt] = now()
            }
            listShops(ctx.householdId)
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.Created, shops)
    }
    patch("/api/shops/{id}") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        val input = call.receive<ShopInput>()
        if (input.name.isBlank()) badRequest("Give the shop a name")
        val shops = db {
            Shops.update({ (Shops.id eq id) and (Shops.householdId eq ctx.householdId) }) { it[name] = input.name.trim() }
            listShops(ctx.householdId)
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(shops)
    }
    delete("/api/shops/{id}") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        db { Shops.deleteWhere { (Shops.id eq id) and (Shops.householdId eq ctx.householdId) } }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }
    post("/api/shops/{id}/forget-order") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        db { ShopCheckoffs.deleteWhere { (ShopCheckoffs.shopId eq id) and (ShopCheckoffs.householdId eq ctx.householdId) } }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }

    // Lists
    get("/api/shopping-lists") {
        val ctx = call.ctx()
        call.respond(db { listSummaries(ctx.householdId) })
    }
    post("/api/shopping-lists") {
        val ctx = call.ctx()
        val input = call.receive<ShoppingListInput>()
        if (input.name.isBlank()) badRequest("Give the list a name")
        val id = db {
            requireShop(ctx.householdId, input.shopId)
            val next = ShoppingLists.select(ShoppingLists.position.max()).where { ShoppingLists.householdId eq ctx.householdId }
                .single()[ShoppingLists.position.max()]?.plus(1) ?: 0
            ShoppingLists.insertAndGetId {
                it[householdId] = ctx.householdId
                it[name] = input.name.trim()
                it[shopId] = input.shopId
                it[position] = next
                it[createdAt] = now()
            }.value
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.Created, db { listDetail(ctx.householdId, id, null) })
    }
    get("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        val shop = call.request.queryParameters["shopId"]?.toLongOrNull()
        call.respond(db { listDetail(ctx.householdId, id, shop) })
    }
    patch("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        val input = call.receive<ShoppingListInput>()
        if (input.name.isBlank()) badRequest("Give the list a name")
        val detail = db {
            requireList(ctx.householdId, id)
            requireShop(ctx.householdId, input.shopId)
            ShoppingLists.update({ ShoppingLists.id eq id }) {
                it[name] = input.name.trim()
                it[shopId] = input.shopId
            }
            listDetail(ctx.householdId, id, null)
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(detail)
    }
    delete("/api/shopping-lists/{id}") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        db { ShoppingLists.deleteWhere { (ShoppingLists.id eq id) and (ShoppingLists.householdId eq ctx.householdId) } }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }
    post("/api/shopping-lists/{id}/clear-checked") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        db {
            requireList(ctx.householdId, id)
            ShoppingItems.deleteWhere { (ShoppingItems.listId eq id) and ShoppingItems.checkedAt.isNotNull() }
        }
        events.publish(ctx.householdId, SHOPPING)
        call.respond(HttpStatusCode.NoContent)
    }

    // Items
    post("/api/shopping-lists/{id}/items") {
        val ctx = call.ctx()
        val listId = pathId("id", call)
        val input = call.receive<ShoppingItemInput>()
        val item = db { getItem(ctx.householdId, addItem(ctx.householdId, ctx.userId, listId, input)) }
        events.publish(ctx.householdId, SHOPPING, item.id)
        call.respond(HttpStatusCode.Created, item)
    }
    post("/api/shopping-lists/{id}/items/bulk") {
        val ctx = call.ctx()
        val listId = pathId("id", call)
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
        val id = pathId("id", call)
        val patch = call.receive<ShoppingItemPatch>()
        val item = db {
            patchItem(ctx.householdId, id, patch)
            getItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, SHOPPING, id)
        if (patch.categoryId != null && item.ingredientId != null) events.publish(ctx.householdId, "ingredients")
        call.respond(item)
    }
    post("/api/shopping-items/{id}/check") {
        val ctx = call.ctx()
        val id = pathId("id", call)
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
        val id = pathId("id", call)
        val item = db {
            uncheckItem(ctx.householdId, id)
            getItem(ctx.householdId, id)
        }
        events.publish(ctx.householdId, SHOPPING, id)
        call.respond(item)
    }
    delete("/api/shopping-items/{id}") {
        val ctx = call.ctx()
        val id = pathId("id", call)
        val n = db { ShoppingItems.deleteWhere { (ShoppingItems.id eq id) and (ShoppingItems.householdId eq ctx.householdId) } }
        if (n == 0) notFound()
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
