package app.lekker.stock

import app.lekker.core.badRequest
import app.lekker.core.checkName
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

fun JdbcTransaction.seedStorage(householdId: Long) {
    StorageLocations.batchInsert(listOf("Freezer" to "freezer", "Fridge" to "fridge", "Cupboard" to "cupboard").withIndex()) { (i, l) ->
        this[StorageLocations.householdId] = householdId
        this[StorageLocations.name] = l.first
        this[StorageLocations.kind] = l.second
        this[StorageLocations.position] = i
    }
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

/** Adds a freezer, fridge or cupboard at the end of the list. */
fun JdbcTransaction.createLocation(householdId: Long, input: LocationInput) {
    validate(input)
    val last = StorageLocations.position.max()
    val next = StorageLocations.select(last).where { StorageLocations.householdId eq householdId }.single()[last]?.plus(1) ?: 0
    StorageLocations.insert {
        it[StorageLocations.householdId] = householdId
        it[name] = input.name.trim()
        it[kind] = input.kind
        it[position] = next
    }
}

fun JdbcTransaction.updateLocation(householdId: Long, id: Long, input: LocationInput) {
    validate(input)
    StorageLocations.update({ (StorageLocations.id eq id) and (StorageLocations.householdId eq householdId) }) {
        it[name] = input.name.trim()
        it[kind] = input.kind
    }
}

fun JdbcTransaction.deleteLocation(householdId: Long, id: Long) {
    StorageLocations.deleteWhere { (StorageLocations.id eq id) and (StorageLocations.householdId eq householdId) }
}

private fun validate(input: LocationInput) {
    checkName(input.name, "Give it a name")
    if (input.kind !in LOCATION_KINDS) badRequest("Unknown kind")
}
