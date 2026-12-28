package app.lekker.ingredients

import app.lekker.core.badRequest
import app.lekker.core.checkName
import app.lekker.core.notFound
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

const val CATEGORIES = "categories"

val DEFAULT_CATEGORIES = listOf(
    "Fruit & veg", "Bakery", "Meat & fish", "Dairy & eggs", "Chilled",
    "Cupboard", "Herbs & spices", "Frozen", "Drinks", "Snacks", "Household", "Other",
)

fun JdbcTransaction.seedCategories(householdId: Long) {
    Categories.batchInsert(DEFAULT_CATEGORIES.withIndex()) { (i, name) ->
        this[Categories.householdId] = householdId
        this[Categories.name] = name
        this[Categories.position] = i
    }
}

fun JdbcTransaction.listCategories(householdId: Long): List<CategoryDto> =
    Categories.selectAll().where { Categories.householdId eq householdId }
        .orderBy(Categories.position to SortOrder.ASC, Categories.id to SortOrder.ASC)
        .map { CategoryDto(it[Categories.id].value, it[Categories.name], it[Categories.position]) }

fun JdbcTransaction.requireCategory(householdId: Long, id: Long?) {
    if (id == null) return
    val ok = Categories.selectAll().where { (Categories.id eq id) and (Categories.householdId eq householdId) }.any()
    if (!ok) badRequest("Unknown aisle")
}

/** Adds an aisle at the end of the walk. */
fun JdbcTransaction.createCategory(householdId: Long, input: CategoryInput) {
    checkName(input.name, "Give the aisle a name")
    val last = Categories.position.max()
    val next = Categories.select(last).where { Categories.householdId eq householdId }.single()[last]?.plus(1) ?: 0
    Categories.insertAndGetId {
        it[Categories.householdId] = householdId
        it[name] = input.name.trim()
        it[position] = next
    }
}

fun JdbcTransaction.renameCategory(householdId: Long, id: Long, input: CategoryInput) {
    checkName(input.name, "Give the aisle a name")
    val n = Categories.update({ (Categories.id eq id) and (Categories.householdId eq householdId) }) {
        it[name] = input.name.trim()
    }
    if (n == 0) notFound()
}

/** Puts the aisles in the order given, first to last. */
fun JdbcTransaction.reorderCategories(householdId: Long, ids: List<Long>) {
    val known = Categories.select(Categories.id).where { Categories.householdId eq householdId }.count()
    if (ids.size > known) badRequest("There aren't that many aisles")
    ids.forEachIndexed { i, id ->
        Categories.update({ (Categories.id eq id) and (Categories.householdId eq householdId) }) { it[position] = i }
    }
}

fun JdbcTransaction.deleteCategory(householdId: Long, id: Long) {
    Categories.deleteWhere { (Categories.id eq id) and (Categories.householdId eq householdId) }
}
