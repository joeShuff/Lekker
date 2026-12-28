package app.lekker.ingredients

import app.lekker.core.MAX_TEXT
import app.lekker.core.badRequest
import app.lekker.core.checkLength
import app.lekker.core.checkName
import app.lekker.core.conflict
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.units.IngredientLineParser.MAX_LINE
import app.lekker.units.Units
import io.ktor.server.routing.get
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.util.concurrent.ConcurrentHashMap

const val INGREDIENTS = "ingredients"

/**
 * Other features count how often an ingredient is used (recipes, lists) by adding a
 * counter here, so the library can show usage and refuse to delete what's in use.
 */
object IngredientUsage {
    private val counters = ConcurrentHashMap<String, JdbcTransaction.(householdId: Long) -> Map<Long, Int>>()

    fun register(name: String, counter: JdbcTransaction.(householdId: Long) -> Map<Long, Int>) {
        counters[name] = counter
    }

    fun counts(tx: JdbcTransaction, householdId: Long): Map<Long, Int> =
        counters.values.map { it(tx, householdId) }.fold(mutableMapOf()) { acc, m ->
            m.forEach { (k, v) -> acc[k] = (acc[k] ?: 0) + v }
            acc
        }
}

private fun ResultRow.toIngredient(categoryName: String?, usage: Int) = IngredientDto(
    id = this[Ingredients.id].value,
    name = this[Ingredients.name],
    pluralName = this[Ingredients.pluralName],
    categoryId = this[Ingredients.categoryId],
    categoryName = categoryName,
    defaultUnit = this[Ingredients.defaultUnit],
    notes = this[Ingredients.notes],
    bulkStored = this[Ingredients.bulkStored],
    usageCount = usage,
)

fun JdbcTransaction.listIngredients(householdId: Long): List<IngredientDto> {
    val usage = IngredientUsage.counts(this, householdId)
    return Ingredients.join(Categories, JoinType.LEFT, Ingredients.categoryId, Categories.id)
        .selectAll().where { Ingredients.householdId eq householdId }
        .orderBy(Ingredients.name.lowerCase() to SortOrder.ASC)
        .map { it.toIngredient(it.getOrNull(Categories.name), usage[it[Ingredients.id].value] ?: 0) }
}

fun JdbcTransaction.getIngredient(householdId: Long, id: Long): IngredientDto {
    val row = Ingredients.join(Categories, JoinType.LEFT, Ingredients.categoryId, Categories.id)
        .selectAll().where { (Ingredients.householdId eq householdId) and (Ingredients.id eq id) }
        .singleOrNull() ?: notFound("Ingredient not found")
    return row.toIngredient(row.getOrNull(Categories.name), IngredientUsage.counts(this, householdId)[id] ?: 0)
}

/** Finds an ingredient by its name or plural, preferring an exact match over a simple singular or plural ("courgettes" finds "courgette"). */
fun JdbcTransaction.findIngredientByName(householdId: Long, name: String): Long? {
    val forms = nameForms(name)
    if (forms.isEmpty()) return null
    val rows = Ingredients.select(Ingredients.id, Ingredients.name, Ingredients.pluralName)
        .where { (Ingredients.householdId eq householdId) and ((Ingredients.name.lowerCase() inList forms) or (Ingredients.pluralName.lowerCase() inList forms)) }
        .toList()
    return forms.firstNotNullOfOrNull { f ->
        rows.firstOrNull { it[Ingredients.name].lowercase() == f || it[Ingredients.pluralName]?.lowercase() == f }
    }?.get(Ingredients.id)?.value
}

/** Returns the id of the ingredient with this name, creating it if the household doesn't have one. */
fun JdbcTransaction.findOrCreateIngredient(householdId: Long, name: String, defaultUnit: String? = null): Long {
    val clean = name.trim().replace(Regex("\\s+"), " ")
    if (clean.isEmpty()) badRequest("Ingredient name can't be empty")
    findIngredientByName(householdId, clean)?.let { return it }
    return Ingredients.insertAndGetId {
        it[Ingredients.householdId] = householdId
        it[Ingredients.name] = clean
        it[Ingredients.defaultUnit] = defaultUnit?.takeIf { u -> Units.isValid(u) }
        it[createdAt] = now()
    }.value
}

private fun JdbcTransaction.validate(householdId: Long, input: IngredientInput, id: Long?) {
    // As long as in a recipe, so any ingredient a recipe adds can be changed here.
    checkName(input.name, "Give the ingredient a name", MAX_LINE)
    checkLength(input.pluralName, MAX_LINE, "The plural")
    checkLength(input.notes, MAX_TEXT, "The notes")
    if (!Units.isValid(input.defaultUnit)) badRequest("Unknown unit ${input.defaultUnit}")
    requireCategory(householdId, input.categoryId)
    val clash = findIngredientByName(householdId, input.name)
    if (clash != null && clash != id) conflict("You already have ${input.name.trim()}")
}

fun JdbcTransaction.createIngredient(householdId: Long, input: IngredientInput): Long {
    validate(householdId, input, null)
    return Ingredients.insertAndGetId {
        it[Ingredients.householdId] = householdId
        it[name] = input.name.trim()
        it[pluralName] = input.pluralName?.trim()?.ifBlank { null }
        it[categoryId] = input.categoryId
        it[defaultUnit] = input.defaultUnit
        it[notes] = input.notes?.trim()?.ifBlank { null }
        if (input.bulkStored != null) it[bulkStored] = input.bulkStored
        it[createdAt] = now()
    }.value
}

fun JdbcTransaction.updateIngredient(householdId: Long, id: Long, input: IngredientInput) {
    getIngredient(householdId, id)
    validate(householdId, input, id)
    Ingredients.update({ (Ingredients.id eq id) and (Ingredients.householdId eq householdId) }) {
        it[name] = input.name.trim()
        it[pluralName] = input.pluralName?.trim()?.ifBlank { null }
        it[categoryId] = input.categoryId
        it[defaultUnit] = input.defaultUnit
        it[notes] = input.notes?.trim()?.ifBlank { null }
        if (input.bulkStored != null) it[bulkStored] = input.bulkStored
    }
}

/** Deletes an unused ingredient. One that's still in a recipe or on a list has to be merged instead. */
fun JdbcTransaction.deleteIngredient(householdId: Long, id: Long) {
    val ing = getIngredient(householdId, id)
    if (ing.usageCount > 0) conflict("${ing.name} is still used in ${ing.usageCount} place(s). Merge it into another ingredient instead.")
    Ingredients.deleteWhere { (Ingredients.id eq id) and (Ingredients.householdId eq householdId) }
}
