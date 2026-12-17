package app.lekker.stock

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.utc
import app.lekker.household.Users
import app.lekker.ingredients.Ingredients
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.Recipes
import app.lekker.units.Units
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

const val STOCK = "stock"

fun JdbcTransaction.seedStorage(householdId: Long) {
    StorageLocations.batchInsert(listOf("Freezer" to "freezer", "Fridge" to "fridge", "Cupboard" to "cupboard").withIndex()) { (i, l) ->
        this[StorageLocations.householdId] = householdId
        this[StorageLocations.name] = l.first
        this[StorageLocations.kind] = l.second
        this[StorageLocations.position] = i
    }
}

private fun parseWhen(text: String?): OffsetDateTime {
    if (text.isNullOrBlank()) return now()
    return runCatching { Instant.parse(text).utc() }.getOrNull()
        ?: runCatching { LocalDate.parse(text).atTime(12, 0).atOffset(ZoneOffset.UTC) }.getOrNull()
        ?: badRequest("Couldn't read the date $text")
}

fun JdbcTransaction.listLocations(householdId: Long): List<LocationDto> {
    val items = StockItems.selectAll().where { StockItems.householdId eq householdId }.toList()
    return StorageLocations.selectAll().where { StorageLocations.householdId eq householdId }
        .orderBy(StorageLocations.position to SortOrder.ASC, StorageLocations.id to SortOrder.ASC)
        .map { l ->
            val id = l[StorageLocations.id].value
            val mine = items.filter { it[StockItems.locationId] == id }
            LocationDto(id, l[StorageLocations.name], l[StorageLocations.kind], mine.size, mine.filter { it[StockItems.unit] == null }.sumOf { it[StockItems.quantity] })
        }
}

fun JdbcTransaction.requireLocation(householdId: Long, id: Long) =
    StorageLocations.selectAll().where { (StorageLocations.id eq id) and (StorageLocations.householdId eq householdId) }
        .singleOrNull() ?: badRequest("Unknown storage place")

fun JdbcTransaction.stockItems(householdId: Long, extra: Op<Boolean>? = null): List<StockItemDto> {
    val where = (StockItems.householdId eq householdId).let { if (extra != null) it and extra else it }
    val rows = StockItems.join(StorageLocations, JoinType.INNER, StockItems.locationId, StorageLocations.id)
        .join(Users, JoinType.LEFT, StockItems.addedBy, Users.id)
        .selectAll().where(where)
        .orderBy(StorageLocations.position to SortOrder.ASC, StockItems.addedAt to SortOrder.ASC)
        .toList()
    val recipeIds = rows.mapNotNull { it[StockItems.recipeId] }.distinct()
    val covers = if (recipeIds.isEmpty()) emptyMap() else RecipePhotos.selectAll()
        .where { RecipePhotos.recipeId inList recipeIds }
        .orderBy(RecipePhotos.position to SortOrder.ASC)
        .groupBy({ it[RecipePhotos.recipeId] }, { it[RecipePhotos.photoId] })
    return rows.map {
        StockItemDto(
            id = it[StockItems.id].value,
            locationId = it[StockItems.locationId],
            locationName = it[StorageLocations.name],
            locationKind = it[StorageLocations.kind],
            name = it[StockItems.name],
            recipeId = it[StockItems.recipeId],
            recipeCoverPhotoId = it[StockItems.recipeId]?.let { r -> covers[r]?.firstOrNull() },
            ingredientId = it[StockItems.ingredientId],
            quantity = it[StockItems.quantity],
            unit = it[StockItems.unit],
            note = it[StockItems.note],
            addedAt = it[StockItems.addedAt].iso(),
            addedBy = it.getOrNull(Users.displayName),
        )
    }
}

fun JdbcTransaction.getStockItem(householdId: Long, id: Long) =
    stockItems(householdId, StockItems.id eq id).singleOrNull() ?: notFound("Not in stock")

private fun JdbcTransaction.logEvent(householdId: Long, userId: Long?, item: StockItemDto, kind: String, quantity: Double) {
    StockEvents.insert {
        it[StockEvents.householdId] = householdId
        it[stockItemId] = item.id
        it[name] = item.name
        it[locationName] = item.locationName
        it[StockEvents.kind] = kind
        it[StockEvents.quantity] = quantity
        it[unit] = item.unit
        it[at] = now()
        it[StockEvents.userId] = userId
    }
}

/** Puts something into storage. Returns the new stock item id. */
fun JdbcTransaction.addStock(householdId: Long, userId: Long?, input: StockInput): Long {
    requireLocation(householdId, input.locationId)
    if (input.quantity <= 0) badRequest("Add at least some")
    if (!Units.isValid(input.unit)) badRequest("Unknown unit ${input.unit}")
    val recipeName = input.recipeId?.let { rid ->
        Recipes.select(Recipes.name).where { (Recipes.id eq rid) and (Recipes.householdId eq householdId) }
            .singleOrNull()?.get(Recipes.name) ?: badRequest("Unknown recipe")
    }
    val ingredientName = input.ingredientId?.let { iid ->
        Ingredients.select(Ingredients.name).where { (Ingredients.id eq iid) and (Ingredients.householdId eq householdId) }
            .singleOrNull()?.get(Ingredients.name) ?: badRequest("Unknown ingredient")
    }
    val name = input.name?.trim()?.ifBlank { null } ?: recipeName ?: ingredientName ?: badRequest("What are you putting away?")
    val id = StockItems.insertAndGetId {
        it[StockItems.householdId] = householdId
        it[locationId] = input.locationId
        it[StockItems.name] = name
        it[recipeId] = input.recipeId
        it[ingredientId] = input.ingredientId
        it[quantity] = input.quantity
        it[unit] = input.unit
        it[note] = input.note?.trim()?.ifBlank { null }
        it[addedAt] = parseWhen(input.addedAt)
        it[addedBy] = userId
        it[updatedAt] = now()
    }.value
    logEvent(householdId, userId, getStockItem(householdId, id), "added", input.quantity)
    return id
}

/** Takes some out of storage, removing the batch once it's all gone. Returns what's left. */
fun JdbcTransaction.useStock(householdId: Long, userId: Long?, id: Long, quantity: Double): Double {
    if (quantity <= 0) badRequest("Use at least some")
    val item = getStockItem(householdId, id)
    val left = (item.quantity - quantity).coerceAtLeast(0.0)
    logEvent(householdId, userId, item, "used", minOf(quantity, item.quantity))
    if (left <= 1e-9) {
        StockItems.deleteWhere { StockItems.id eq id }
    } else {
        StockItems.update({ StockItems.id eq id }) {
            it[StockItems.quantity] = left
            it[updatedAt] = now()
        }
    }
    return left
}

fun Route.stockRoutes(events: EventBus) {
    fun io.ktor.server.application.ApplicationCall.id() = parameters["id"]?.toLongOrNull() ?: notFound()

    get("/api/storage") {
        val ctx = call.ctx()
        call.respond(db { listLocations(ctx.householdId) })
    }
    post("/api/storage") {
        val ctx = call.ctx()
        val input = call.receive<LocationInput>()
        if (input.name.isBlank()) badRequest("Give it a name")
        if (input.kind !in LOCATION_KINDS) badRequest("Unknown kind")
        val list = db {
            val next = StorageLocations.select(StorageLocations.position.max()).where { StorageLocations.householdId eq ctx.householdId }
                .single()[StorageLocations.position.max()]?.plus(1) ?: 0
            StorageLocations.insert {
                it[householdId] = ctx.householdId
                it[name] = input.name.trim()
                it[kind] = input.kind
                it[position] = next
            }
            listLocations(ctx.householdId)
        }
        events.publish(ctx.householdId, STOCK)
        call.respond(HttpStatusCode.Created, list)
    }
    patch("/api/storage/{id}") {
        val ctx = call.ctx()
        val id = call.id()
        val input = call.receive<LocationInput>()
        if (input.name.isBlank()) badRequest("Give it a name")
        if (input.kind !in LOCATION_KINDS) badRequest("Unknown kind")
        val list = db {
            StorageLocations.update({ (StorageLocations.id eq id) and (StorageLocations.householdId eq ctx.householdId) }) {
                it[name] = input.name.trim()
                it[kind] = input.kind
            }
            listLocations(ctx.householdId)
        }
        events.publish(ctx.householdId, STOCK)
        call.respond(list)
    }
    delete("/api/storage/{id}") {
        val ctx = call.ctx()
        val id = call.id()
        db { StorageLocations.deleteWhere { (StorageLocations.id eq id) and (StorageLocations.householdId eq ctx.householdId) } }
        events.publish(ctx.householdId, STOCK)
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/stock") {
        val ctx = call.ctx()
        val location = call.request.queryParameters["locationId"]?.toLongOrNull()
        val recipe = call.request.queryParameters["recipeId"]?.toLongOrNull()
        call.respond(db {
            stockItems(
                ctx.householdId,
                listOfNotNull(location?.let { StockItems.locationId eq it }, recipe?.let { StockItems.recipeId eq it })
                    .reduceOrNull { a, b -> a and b },
            )
        })
    }
    post("/api/stock") {
        val ctx = call.ctx()
        val input = call.receive<StockInput>()
        val item = db { getStockItem(ctx.householdId, addStock(ctx.householdId, ctx.userId, input)) }
        events.publish(ctx.householdId, STOCK, item.id)
        call.respond(HttpStatusCode.Created, item)
    }
    patch("/api/stock/{id}") {
        val ctx = call.ctx()
        val id = call.id()
        val patch = call.receive<StockPatch>()
        val item = db {
            val before = getStockItem(ctx.householdId, id)
            patch.locationId?.let { requireLocation(ctx.householdId, it) }
            if (patch.quantity != null && patch.quantity <= 0) badRequest("Quantity must be more than zero")
            if (patch.name != null && patch.name.isBlank()) badRequest("Name can't be empty")
            StockItems.update({ StockItems.id eq id }) {
                patch.name?.let { n -> it[name] = n.trim() }
                patch.locationId?.let { l -> it[locationId] = l }
                patch.quantity?.let { q -> it[quantity] = q }
                patch.note?.let { n -> it[note] = n.trim().ifBlank { null } }
                patch.addedAt?.let { a -> it[addedAt] = parseWhen(a) }
                it[updatedAt] = now()
            }
            val after = getStockItem(ctx.householdId, id)
            if (patch.locationId != null && patch.locationId != before.locationId) logEvent(ctx.householdId, ctx.userId, after, "moved", after.quantity)
            after
        }
        events.publish(ctx.householdId, STOCK, id)
        call.respond(item)
    }
    post("/api/stock/{id}/use") {
        val ctx = call.ctx()
        val id = call.id()
        val req = runCatching { call.receive<UseRequest>() }.getOrDefault(UseRequest())
        db { useStock(ctx.householdId, ctx.userId, id, req.quantity) }
        events.publish(ctx.householdId, STOCK, id)
        call.respond(HttpStatusCode.NoContent)
    }
    delete("/api/stock/{id}") {
        val ctx = call.ctx()
        val id = call.id()
        db {
            val item = getStockItem(ctx.householdId, id)
            logEvent(ctx.householdId, ctx.userId, item, "discarded", item.quantity)
            StockItems.deleteWhere { StockItems.id eq id }
        }
        events.publish(ctx.householdId, STOCK, id)
        call.respond(HttpStatusCode.NoContent)
    }
    get("/api/stock/history") {
        val ctx = call.ctx()
        val events = db {
            StockEvents.join(Users, JoinType.LEFT, StockEvents.userId, Users.id).selectAll()
                .where { StockEvents.householdId eq ctx.householdId }
                .orderBy(StockEvents.at to SortOrder.DESC).limit(100)
                .map {
                    StockEventDto(
                        it[StockEvents.id].value, it[StockEvents.stockItemId], it[StockEvents.name], it[StockEvents.locationName],
                        it[StockEvents.kind], it[StockEvents.quantity], it[StockEvents.unit], it[StockEvents.at].iso(), it.getOrNull(Users.displayName),
                    )
                }
        }
        call.respond(events)
    }
}
