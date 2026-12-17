package app.lekker.ingredients

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.conflict
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.units.IngredientLineParser
import app.lekker.units.ParsedLine
import app.lekker.units.UnitDef
import app.lekker.units.Units
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

@Serializable
data class CategoryDto(val id: Long, val name: String, val position: Int)

@Serializable
data class IngredientDto(
    val id: Long,
    val name: String,
    val pluralName: String? = null,
    val categoryId: Long? = null,
    val categoryName: String? = null,
    val defaultUnit: String? = null,
    val notes: String? = null,
    val usageCount: Int = 0,
)

@Serializable
data class IngredientInput(
    val name: String,
    val pluralName: String? = null,
    val categoryId: Long? = null,
    val defaultUnit: String? = null,
    val notes: String? = null,
)

@Serializable
data class CategoryInput(val name: String)

@Serializable
data class CategoryOrder(val ids: List<Long>)

@Serializable
data class ParseRequest(val lines: List<String>)

@Serializable
data class ParsedLineDto(val amount: Double?, val unit: String?, val name: String, val note: String?, val ingredientId: Long?)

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

/**
 * Other features count how often an ingredient is used (recipes, lists) by adding a
 * counter here, so the library can show usage and refuse to delete what's in use.
 */
object IngredientUsage {
    private val counters = java.util.concurrent.ConcurrentHashMap<String, JdbcTransaction.(householdId: Long) -> Map<Long, Int>>()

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

fun JdbcTransaction.findIngredientByName(householdId: Long, name: String): Long? {
    val n = name.trim().lowercase()
    return Ingredients.select(Ingredients.id)
        .where { (Ingredients.householdId eq householdId) and ((Ingredients.name.lowerCase() eq n) or (Ingredients.pluralName.lowerCase() eq n)) }
        .firstOrNull()?.get(Ingredients.id)?.value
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

fun JdbcTransaction.listCategories(householdId: Long): List<CategoryDto> =
    Categories.selectAll().where { Categories.householdId eq householdId }
        .orderBy(Categories.position to SortOrder.ASC, Categories.id to SortOrder.ASC)
        .map { CategoryDto(it[Categories.id].value, it[Categories.name], it[Categories.position]) }

fun JdbcTransaction.requireCategory(householdId: Long, id: Long?) {
    if (id == null) return
    val ok = Categories.selectAll().where { (Categories.id eq id) and (Categories.householdId eq householdId) }.any()
    if (!ok) badRequest("Unknown aisle")
}

private fun validate(input: IngredientInput) {
    if (input.name.isBlank()) badRequest("Give the ingredient a name")
    if (!Units.isValid(input.defaultUnit)) badRequest("Unknown unit ${input.defaultUnit}")
}

fun Route.ingredientRoutes(events: EventBus) {
    get("/api/units") { call.respond<List<UnitDef>>(Units.all) }

    post("/api/parse-ingredients") {
        val ctx = call.ctx()
        val req = call.receive<ParseRequest>()
        val parsed = req.lines.filter { it.isNotBlank() }.map(IngredientLineParser::parse)
        val result = db {
            parsed.map { p: ParsedLine ->
                ParsedLineDto(p.amount, p.unit, p.name, p.note, findIngredientByName(ctx.householdId, p.name))
            }
        }
        call.respond(result)
    }

    get("/api/ingredients") {
        val ctx = call.ctx()
        call.respond(db { listIngredients(ctx.householdId) })
    }

    get("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        call.respond(db { getIngredient(ctx.householdId, id) })
    }

    post("/api/ingredients") {
        val ctx = call.ctx()
        val input = call.receive<IngredientInput>()
        validate(input)
        val created = db {
            requireCategory(ctx.householdId, input.categoryId)
            if (findIngredientByName(ctx.householdId, input.name) != null) conflict("You already have ${input.name.trim()}")
            val id = Ingredients.insertAndGetId {
                it[householdId] = ctx.householdId
                it[name] = input.name.trim()
                it[pluralName] = input.pluralName?.trim()?.ifBlank { null }
                it[categoryId] = input.categoryId
                it[defaultUnit] = input.defaultUnit
                it[notes] = input.notes?.trim()?.ifBlank { null }
                it[createdAt] = now()
            }.value
            getIngredient(ctx.householdId, id)
        }
        events.publish(ctx.householdId, "ingredients", created.id)
        call.respond(HttpStatusCode.Created, created)
    }

    put("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val input = call.receive<IngredientInput>()
        validate(input)
        val updated = db {
            getIngredient(ctx.householdId, id)
            requireCategory(ctx.householdId, input.categoryId)
            val clash = Ingredients.select(Ingredients.id).where {
                (Ingredients.householdId eq ctx.householdId) and
                    (Ingredients.name.lowerCase() eq input.name.trim().lowercase()) and (Ingredients.id neq id)
            }.any()
            if (clash) conflict("You already have ${input.name.trim()}")
            Ingredients.update({ (Ingredients.id eq id) and (Ingredients.householdId eq ctx.householdId) }) {
                it[name] = input.name.trim()
                it[pluralName] = input.pluralName?.trim()?.ifBlank { null }
                it[categoryId] = input.categoryId
                it[defaultUnit] = input.defaultUnit
                it[notes] = input.notes?.trim()?.ifBlank { null }
            }
            getIngredient(ctx.householdId, id)
        }
        events.publish(ctx.householdId, "ingredients", id)
        call.respond(updated)
    }

    delete("/api/ingredients/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        db {
            val ing = getIngredient(ctx.householdId, id)
            if (ing.usageCount > 0) conflict("${ing.name} is still used in ${ing.usageCount} place(s). Merge it into another ingredient instead.")
            Ingredients.deleteWhere { (Ingredients.id eq id) and (Ingredients.householdId eq ctx.householdId) }
        }
        events.publish(ctx.householdId, "ingredients", id)
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/categories") {
        val ctx = call.ctx()
        call.respond(db { listCategories(ctx.householdId) })
    }

    post("/api/categories") {
        val ctx = call.ctx()
        val input = call.receive<CategoryInput>()
        if (input.name.isBlank()) badRequest("Give the aisle a name")
        val list = db {
            val next = Categories.select(Categories.position.max()).where { Categories.householdId eq ctx.householdId }
                .single()[Categories.position.max()]?.plus(1) ?: 0
            Categories.insertAndGetId {
                it[householdId] = ctx.householdId
                it[name] = input.name.trim()
                it[position] = next
            }
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, "categories")
        call.respond(HttpStatusCode.Created, list)
    }

    patch("/api/categories/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val input = call.receive<CategoryInput>()
        if (input.name.isBlank()) badRequest("Give the aisle a name")
        val list = db {
            val n = Categories.update({ (Categories.id eq id) and (Categories.householdId eq ctx.householdId) }) {
                it[name] = input.name.trim()
            }
            if (n == 0) notFound()
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, "categories")
        call.respond(list)
    }

    put("/api/categories/order") {
        val ctx = call.ctx()
        val order = call.receive<CategoryOrder>()
        val list = db {
            order.ids.forEachIndexed { i, id ->
                Categories.update({ (Categories.id eq id) and (Categories.householdId eq ctx.householdId) }) {
                    it[position] = i
                }
            }
            listCategories(ctx.householdId)
        }
        events.publish(ctx.householdId, "categories")
        call.respond(list)
    }

    delete("/api/categories/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        db { Categories.deleteWhere { (Categories.id eq id) and (Categories.householdId eq ctx.householdId) } }
        events.publish(ctx.householdId, "categories")
        events.publish(ctx.householdId, "ingredients")
        call.respond(HttpStatusCode.NoContent)
    }
}
