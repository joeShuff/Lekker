package app.lekker.plan

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.recipes.RecipeIngredients
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.Recipes
import app.lekker.stock.STOCK
import app.lekker.stock.StockItems
import app.lekker.stock.useStock
import app.lekker.units.Units
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.between
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate

object MealPlan : LongIdTable("meal_plan") {
    val householdId = long("household_id")
    val date = date("date")
    val slot = text("slot")
    val title = text("title")
    val recipeId = long("recipe_id").nullable()
    val stockItemId = long("stock_item_id").nullable()
    val servings = integer("servings").nullable()
    val note = text("note").nullable()
    val done = bool("done")
    val createdBy = long("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

const val PLAN = "plan"
val SLOTS = listOf("breakfast", "lunch", "dinner", "snack")

@Serializable
data class MealDto(
    val id: Long,
    val date: String,
    val slot: String,
    val title: String,
    val recipeId: Long? = null,
    val stockItemId: Long? = null,
    /** True when the planned freezer batch has since been used up or thrown out. */
    val stockGone: Boolean = false,
    val coverPhotoId: Long? = null,
    val servings: Int? = null,
    val note: String? = null,
    val done: Boolean = false,
)

@Serializable
data class MealInput(
    val date: String,
    val slot: String = "dinner",
    val title: String? = null,
    val recipeId: Long? = null,
    val stockItemId: Long? = null,
    val servings: Int? = null,
    val note: String? = null,
)

@Serializable
data class MealPatch(
    val date: String? = null,
    val slot: String? = null,
    val title: String? = null,
    val servings: Int? = null,
    val note: String? = null,
)

@Serializable
data class DoneRequest(val done: Boolean = true, val useStock: Boolean = true)

@Serializable
data class PlannedIngredient(
    val ingredientId: Long,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val categoryName: String? = null,
    val recipes: List<String>,
    val recipeIds: List<Long>,
    /** The household has some of this in the fridge, freezer or cupboard. */
    val inStock: Boolean = false,
    val optional: Boolean = false,
)

private fun parseDate(s: String?): LocalDate =
    runCatching { LocalDate.parse(s) }.getOrNull() ?: badRequest("Dates look like 2026-12-17")

fun JdbcTransaction.meals(householdId: Long, from: LocalDate, to: LocalDate, id: Long? = null): List<MealDto> {
    val rows = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and
            (if (id != null) MealPlan.id eq id else MealPlan.date.between(from, to))
    }.orderBy(MealPlan.date to SortOrder.ASC, MealPlan.id to SortOrder.ASC).toList()
    val recipeIds = rows.mapNotNull { it[MealPlan.recipeId] }.distinct()
    val covers = if (recipeIds.isEmpty()) emptyMap() else RecipePhotos.selectAll()
        .where { RecipePhotos.recipeId inList recipeIds }.orderBy(RecipePhotos.position to SortOrder.ASC)
        .groupBy({ it[RecipePhotos.recipeId] }, { it[RecipePhotos.photoId] })
    val stockIds = rows.mapNotNull { it[MealPlan.stockItemId] }
    val existingStock = if (stockIds.isEmpty()) emptySet() else
        StockItems.select(StockItems.id).where { StockItems.id inList stockIds }.map { it[StockItems.id].value }.toSet()
    return rows.map {
        MealDto(
            id = it[MealPlan.id].value,
            date = it[MealPlan.date].toString(),
            slot = it[MealPlan.slot],
            title = it[MealPlan.title],
            recipeId = it[MealPlan.recipeId],
            stockItemId = it[MealPlan.stockItemId],
            stockGone = it[MealPlan.stockItemId]?.let { s -> s !in existingStock } ?: false,
            coverPhotoId = it[MealPlan.recipeId]?.let { r -> covers[r]?.firstOrNull() },
            servings = it[MealPlan.servings],
            note = it[MealPlan.note],
            done = it[MealPlan.done],
        )
    }.sortedWith(compareBy({ it.date }, { SLOTS.indexOf(it.slot) }, { it.id }))
}

fun JdbcTransaction.meal(householdId: Long, id: Long) =
    meals(householdId, LocalDate.MIN, LocalDate.MAX, id).singleOrNull() ?: notFound("Meal not found")

/**
 * Everything the recipes planned between [from] and [to] need, scaled to the planned servings
 * and added up per ingredient. Meals from the freezer and meals already eaten are skipped.
 */
fun JdbcTransaction.plannedIngredients(householdId: Long, from: LocalDate, to: LocalDate): List<PlannedIngredient> {
    val planned = MealPlan.join(Recipes, JoinType.INNER, MealPlan.recipeId, Recipes.id)
        .selectAll().where {
            (MealPlan.householdId eq householdId) and MealPlan.date.between(from, to) and
                (MealPlan.done eq false) and MealPlan.recipeId.isNotNull() and MealPlan.stockItemId.isNull()
        }.map { Triple(it[Recipes.id].value, it[Recipes.name], (it[MealPlan.servings] ?: it[Recipes.servings]).toDouble() / it[Recipes.servings]) }
    if (planned.isEmpty()) return emptyList()

    val lines = RecipeIngredients.join(Ingredients, JoinType.INNER, RecipeIngredients.ingredientId, Ingredients.id)
        .join(Categories, JoinType.LEFT, Ingredients.categoryId, Categories.id)
        .selectAll().where { RecipeIngredients.recipeId inList planned.map { it.first }.distinct() }
        .orderBy(RecipeIngredients.position to SortOrder.ASC).toList()
    val stocked = StockItems.select(StockItems.ingredientId)
        .where { (StockItems.householdId eq householdId) and StockItems.ingredientId.isNotNull() }
        .mapNotNull { it[StockItems.ingredientId] }.toSet()

    data class Acc(val id: Long, val name: String, var amount: Double?, val unit: String?, val cat: String?, val recipes: LinkedHashMap<Long, String>, var optional: Boolean)
    val acc = LinkedHashMap<Pair<Long, String>, Acc>()
    for ((recipeId, recipeName, scale) in planned) {
        for (l in lines.filter { it[RecipeIngredients.recipeId] == recipeId }) {
            val ingId = l[RecipeIngredients.ingredientId]
            val unit = l[RecipeIngredients.unit]
            val amount = l[RecipeIngredients.amount]?.times(scale)
            val dimension = Units[unit]?.dimension ?: "count"
            val key = ingId to dimension
            val existing = acc[key]
            if (existing == null) {
                acc[key] = Acc(ingId, l[Ingredients.name], amount, unit, l.getOrNull(Categories.name), linkedMapOf(recipeId to recipeName), l[RecipeIngredients.optional])
            } else {
                existing.recipes[recipeId] = recipeName
                existing.optional = existing.optional && l[RecipeIngredients.optional]
                if (amount != null) {
                    existing.amount = (existing.amount ?: 0.0) + (Units.convert(amount, unit, existing.unit) ?: amount)
                }
            }
        }
    }
    return acc.values.map {
        PlannedIngredient(it.id, it.name, it.amount, it.unit, it.cat, it.recipes.values.toList(), it.recipes.keys.toList(), it.id in stocked, it.optional)
    }
}

fun Route.mealPlanRoutes(events: EventBus) {
    fun ApplicationCall.id() = parameters["id"]?.toLongOrNull() ?: notFound()

    get("/api/meal-plan") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        if (to.isBefore(from) || from.plusDays(100).isBefore(to)) badRequest("Ask for up to 100 days at a time")
        call.respond(db { meals(ctx.householdId, from, to) })
    }

    get("/api/meal-plan/ingredients") {
        val ctx = call.ctx()
        val from = parseDate(call.request.queryParameters["from"])
        val to = parseDate(call.request.queryParameters["to"])
        call.respond(db { plannedIngredients(ctx.householdId, from, to) })
    }

    post("/api/meal-plan") {
        val ctx = call.ctx()
        val input = call.receive<MealInput>()
        if (input.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
        if (input.servings != null && input.servings !in 1..100) badRequest("Servings must be between 1 and 100")
        val meal = db {
            val recipe = input.recipeId?.let { rid ->
                Recipes.selectAll().where { (Recipes.id eq rid) and (Recipes.householdId eq ctx.householdId) }.singleOrNull()
                    ?: badRequest("Unknown recipe")
            }
            val stock = input.stockItemId?.let { sid ->
                StockItems.selectAll().where { (StockItems.id eq sid) and (StockItems.householdId eq ctx.householdId) }.singleOrNull()
                    ?: badRequest("That's not in the freezer any more")
            }
            val title = input.title?.trim()?.ifBlank { null }
                ?: stock?.get(StockItems.name) ?: recipe?.get(Recipes.name) ?: badRequest("What's for dinner?")
            val id = MealPlan.insertAndGetId {
                it[householdId] = ctx.householdId
                it[date] = parseDate(input.date)
                it[slot] = input.slot
                it[MealPlan.title] = title
                it[recipeId] = input.recipeId ?: stock?.get(StockItems.recipeId)
                it[stockItemId] = input.stockItemId
                it[servings] = input.servings ?: if (stock != null) null else recipe?.get(Recipes.servings)
                it[note] = input.note?.trim()?.ifBlank { null }
                it[createdBy] = ctx.userId
                it[createdAt] = now()
            }.value
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, meal.id)
        call.respond(HttpStatusCode.Created, meal)
    }

    patch("/api/meal-plan/{id}") {
        val ctx = call.ctx()
        val id = call.id()
        val patch = call.receive<MealPatch>()
        if (patch.slot != null && patch.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
        val meal = db {
            meal(ctx.householdId, id)
            MealPlan.update({ MealPlan.id eq id }) {
                patch.date?.let { d -> it[date] = parseDate(d) }
                patch.slot?.let { s -> it[slot] = s }
                patch.title?.trim()?.takeIf { t -> t.isNotEmpty() }?.let { t -> it[title] = t }
                patch.servings?.let { s -> it[servings] = s }
                patch.note?.let { n -> it[note] = n.trim().ifBlank { null } }
            }
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        call.respond(meal)
    }

    post("/api/meal-plan/{id}/done") {
        val ctx = call.ctx()
        val id = call.id()
        val req = runCatching { call.receive<DoneRequest>() }.getOrDefault(DoneRequest())
        var usedStock = false
        val meal = db {
            val m = meal(ctx.householdId, id)
            if (req.done && !m.done && req.useStock && m.stockItemId != null && !m.stockGone) {
                useStock(ctx.householdId, ctx.userId, m.stockItemId, (m.servings ?: 1).toDouble())
                usedStock = true
            }
            MealPlan.update({ MealPlan.id eq id }) { it[done] = req.done }
            meal(ctx.householdId, id)
        }
        events.publish(ctx.householdId, PLAN, id)
        if (usedStock) events.publish(ctx.householdId, STOCK)
        call.respond(meal)
    }

    delete("/api/meal-plan/{id}") {
        val ctx = call.ctx()
        val id = call.id()
        val n = db { MealPlan.deleteWhere { (MealPlan.id eq id) and (MealPlan.householdId eq ctx.householdId) } }
        if (n == 0) notFound()
        events.publish(ctx.householdId, PLAN, id)
        call.respond(HttpStatusCode.NoContent)
    }
}
