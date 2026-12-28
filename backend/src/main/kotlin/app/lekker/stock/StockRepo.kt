package app.lekker.stock

import app.lekker.core.MAX_NAME
import app.lekker.core.MAX_TEXT
import app.lekker.core.badRequest
import app.lekker.core.checkAmount
import app.lekker.core.checkLength
import app.lekker.core.conflict
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.utc
import app.lekker.household.Users
import app.lekker.ingredients.Ingredients
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.Recipes
import app.lekker.units.Units
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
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

private fun parseWhen(text: String?): OffsetDateTime {
    if (text.isNullOrBlank()) return now()
    return runCatching { Instant.parse(text).utc() }.getOrNull()
        ?: runCatching { LocalDate.parse(text).atTime(12, 0).atOffset(ZoneOffset.UTC) }.getOrNull()
        ?: badRequest("Couldn't read the date $text")
}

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
    checkAmount(input.quantity)
    checkLength(input.name, MAX_NAME, "The name")
    checkLength(input.note, MAX_TEXT, "The note")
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

/** Puts [quantity] back that was taken from [batch], bringing the batch back as it was if it has gone. */
fun JdbcTransaction.returnStock(householdId: Long, userId: Long?, batch: StockItemDto, quantity: Double) {
    val there = stockItems(householdId, StockItems.id eq batch.id).singleOrNull()
    if (there != null) {
        StockItems.update({ StockItems.id eq batch.id }) {
            it[StockItems.quantity] = there.quantity + quantity
            it[updatedAt] = now()
        }
    } else {
        val placeThere = StorageLocations.selectAll().where { (StorageLocations.id eq batch.locationId) and (StorageLocations.householdId eq householdId) }.any()
        if (!placeThere) conflict("This can't be undone, as ${batch.locationName} isn't there any more to put it back in")
        // What it was made from may have been deleted in the meantime.
        val recipe = batch.recipeId?.takeIf { r -> Recipes.selectAll().where { (Recipes.id eq r) and (Recipes.householdId eq householdId) }.any() }
        val ingredient = batch.ingredientId?.takeIf { i -> Ingredients.selectAll().where { (Ingredients.id eq i) and (Ingredients.householdId eq householdId) }.any() }
        StockItems.insert {
            it[id] = batch.id
            it[StockItems.householdId] = householdId
            it[locationId] = batch.locationId
            it[name] = batch.name
            it[recipeId] = recipe
            it[ingredientId] = ingredient
            it[StockItems.quantity] = quantity
            it[unit] = batch.unit
            it[note] = batch.note
            it[addedAt] = OffsetDateTime.parse(batch.addedAt)
            it[addedBy] = userId
            it[updatedAt] = now()
        }
    }
    logEvent(householdId, userId, getStockItem(householdId, batch.id), "added", quantity)
}

/** What's stored, optionally only in one place or made from one recipe. */
fun JdbcTransaction.findStock(householdId: Long, locationId: Long?, recipeId: Long?): List<StockItemDto> =
    stockItems(
        householdId,
        listOfNotNull(locationId?.let { StockItems.locationId eq it }, recipeId?.let { StockItems.recipeId eq it })
            .reduceOrNull { a, b -> a and b },
    )

/** Changes a stored batch. Moving it somewhere else is logged. */
fun JdbcTransaction.updateStock(householdId: Long, userId: Long?, id: Long, patch: StockPatch) {
    val before = getStockItem(householdId, id)
    patch.locationId?.let { requireLocation(householdId, it) }
    if (patch.quantity != null && patch.quantity <= 0) badRequest("Quantity must be more than zero")
    if (patch.name != null && patch.name.isBlank()) badRequest("Name can't be empty")
    checkAmount(patch.quantity)
    checkLength(patch.name, MAX_NAME, "The name")
    checkLength(patch.note, MAX_TEXT, "The note")
    StockItems.update({ StockItems.id eq id }) {
        patch.name?.let { n -> it[name] = n.trim() }
        patch.locationId?.let { l -> it[locationId] = l }
        patch.quantity?.let { q -> it[quantity] = q }
        patch.note?.let { n -> it[note] = n.trim().ifBlank { null } }
        patch.addedAt?.let { a -> it[addedAt] = parseWhen(a) }
        it[updatedAt] = now()
    }
    val after = getStockItem(householdId, id)
    if (patch.locationId != null && patch.locationId != before.locationId) logEvent(householdId, userId, after, "moved", after.quantity)
}

/** Throws a batch away, logging it. */
fun JdbcTransaction.discardStock(householdId: Long, userId: Long?, id: Long) {
    val item = getStockItem(householdId, id)
    logEvent(householdId, userId, item, "discarded", item.quantity)
    StockItems.deleteWhere { StockItems.id eq id }
}

/** The last [limit] things that went in, came out, moved or were thrown away. */
fun JdbcTransaction.stockHistory(householdId: Long, since: OffsetDateTime? = null, limit: Int = 100): List<StockEventDto> =
    StockEvents.join(Users, JoinType.LEFT, StockEvents.userId, Users.id).selectAll()
        .where { (StockEvents.householdId eq householdId).let { if (since != null) it and (StockEvents.at greaterEq since) else it } }
        .orderBy(StockEvents.at to SortOrder.DESC, StockEvents.id to SortOrder.DESC).limit(limit)
        .map {
            StockEventDto(
                it[StockEvents.id].value, it[StockEvents.stockItemId], it[StockEvents.name], it[StockEvents.locationName],
                it[StockEvents.kind], it[StockEvents.quantity], it[StockEvents.unit], it[StockEvents.at].iso(), it.getOrNull(Users.displayName),
            )
        }
