package app.lekker.plan

import app.lekker.core.badRequest
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.recipes.RecipeIngredients
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.Recipes
import app.lekker.stock.StockItems
import app.lekker.stock.useStock
import app.lekker.units.Units
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.between
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate

const val PLAN = "plan"

fun parseDate(s: String?): LocalDate =
    runCatching { LocalDate.parse(s) }.getOrNull() ?: badRequest("Dates look like 2026-12-17")

/** Up to 100 days of the plan. */
fun checkRange(from: LocalDate, to: LocalDate) {
    if (to.isBefore(from) || from.plusDays(100).isBefore(to)) badRequest("Ask for up to 100 days at a time")
}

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

/** Plans a meal: a recipe, a freezer batch or just a title. Returns its id. */
fun JdbcTransaction.addMeal(householdId: Long, userId: Long?, input: MealInput): Long {
    if (input.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
    if (input.servings != null && input.servings !in 1..100) badRequest("Servings must be between 1 and 100")
    val recipe = input.recipeId?.let { rid ->
        Recipes.selectAll().where { (Recipes.id eq rid) and (Recipes.householdId eq householdId) }.singleOrNull()
            ?: badRequest("Unknown recipe")
    }
    val stock = input.stockItemId?.let { sid ->
        StockItems.selectAll().where { (StockItems.id eq sid) and (StockItems.householdId eq householdId) }.singleOrNull()
            ?: badRequest("That's not in the freezer any more")
    }
    val title = input.title?.trim()?.ifBlank { null }
        ?: stock?.get(StockItems.name) ?: recipe?.get(Recipes.name) ?: badRequest("What's for dinner?")
    return MealPlan.insertAndGetId {
        it[MealPlan.householdId] = householdId
        it[date] = parseDate(input.date)
        it[slot] = input.slot
        it[MealPlan.title] = title
        it[recipeId] = input.recipeId ?: stock?.get(StockItems.recipeId)
        it[stockItemId] = input.stockItemId
        it[servings] = input.servings ?: if (stock != null) null else recipe?.get(Recipes.servings)
        it[note] = input.note?.trim()?.ifBlank { null }
        it[createdBy] = userId
        it[createdAt] = now()
    }.value
}

fun JdbcTransaction.updateMeal(householdId: Long, id: Long, patch: MealPatch) {
    if (patch.slot != null && patch.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
    if (patch.servings != null && patch.servings !in 1..100) badRequest("Servings must be between 1 and 100")
    meal(householdId, id)
    MealPlan.update({ MealPlan.id eq id }) {
        patch.date?.let { d -> it[date] = parseDate(d) }
        patch.slot?.let { s -> it[slot] = s }
        patch.title?.trim()?.takeIf { t -> t.isNotEmpty() }?.let { t -> it[title] = t }
        patch.servings?.let { s -> it[servings] = s }
        patch.note?.let { n -> it[note] = n.trim().ifBlank { null } }
    }
}

/** Moves a meal to [MoveRequest.date], swapping it with the meals in the same slot there if asked. */
fun JdbcTransaction.moveMeal(householdId: Long, id: Long, req: MoveRequest) {
    val m = meal(householdId, id)
    val from = LocalDate.parse(m.date)
    val to = parseDate(req.date)
    if (from == to) return
    if (req.swap) {
        MealPlan.update({
            (MealPlan.householdId eq householdId) and (MealPlan.date eq to) and (MealPlan.slot eq m.slot)
        }) { it[date] = from }
    }
    MealPlan.update({ MealPlan.id eq id }) { it[date] = to }
}

/**
 * Marks a meal eaten (or not). Eating a planned freezer batch takes its servings out of the
 * freezer unless [DoneRequest.useStock] is off. Returns true when stock was used.
 */
fun JdbcTransaction.markDone(householdId: Long, userId: Long?, id: Long, req: DoneRequest): Boolean {
    val m = meal(householdId, id)
    val useIt = req.done && !m.done && req.useStock && m.stockItemId != null && !m.stockGone
    if (useIt) useStock(householdId, userId, m.stockItemId!!, (m.servings ?: 1).toDouble())
    MealPlan.update({ MealPlan.id eq id }) { it[done] = req.done }
    return useIt
}

fun JdbcTransaction.deleteMeal(householdId: Long, id: Long) {
    val n = MealPlan.deleteWhere { (MealPlan.id eq id) and (MealPlan.householdId eq householdId) }
    if (n == 0) notFound("Meal not found")
}
