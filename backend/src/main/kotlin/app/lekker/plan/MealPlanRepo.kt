package app.lekker.plan

import app.lekker.auth.Ctx
import app.lekker.core.MAX_ATTACHED
import app.lekker.core.MAX_NAME
import app.lekker.core.MAX_TEXT
import app.lekker.core.badRequest
import app.lekker.core.checkCount
import app.lekker.core.checkLength
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.core.readDate
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.RecipeIngredients
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.Recipes
import app.lekker.shopping.UndoneEvent
import app.lekker.stock.StockItems
import app.lekker.stock.getStockItem
import app.lekker.stock.useStock
import app.lekker.units.Units
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.alias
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
import app.lekker.photos.Photos
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.batchInsert
import java.time.LocalDate

const val PLAN = "plan"

fun parseDate(s: String?): LocalDate =
    readDate(s) ?: badRequest("Dates look like 2026-12-17")

/** Up to 100 days of the plan. */
fun checkRange(from: LocalDate, to: LocalDate) {
    if (to.isBefore(from) || from.plusDays(100).isBefore(to)) badRequest("Ask for up to 100 days at a time")
}

fun JdbcTransaction.meals(householdId: Long, from: LocalDate, to: LocalDate, id: Long? = null): List<MealDto> {
    val rows = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and
            (if (id != null) MealPlan.id eq id else MealPlan.date.between(from, to))
    }.orderBy(MealPlan.date to SortOrder.ASC, MealPlan.id to SortOrder.ASC).toList()
    return toMeals(rows).sortedWith(compareBy({ it.date }, { SLOTS.indexOf(it.slot) }, { it.id }))
}

/** A meal counts as eaten once it's marked done or its day has passed. */
internal fun eaten(today: LocalDate) = (MealPlan.done eq true) or (MealPlan.date less today)

/** The times a recipe was eaten, newest first, with how they went. */
fun JdbcTransaction.recipeHistory(householdId: Long, recipeId: Long, today: LocalDate): List<MealDto> {
    val rows = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and (MealPlan.recipeId eq recipeId) and eaten(today)
    }.orderBy(MealPlan.date to SortOrder.DESC, MealPlan.id to SortOrder.DESC).limit(100).toList()
    return toMeals(rows).sortedWith(compareByDescending<MealDto> { it.date }.thenByDescending { SLOTS.indexOf(it.slot) }.thenByDescending { it.id })
}

/** The last day each recipe was eaten. */
fun JdbcTransaction.lastEaten(householdId: Long, today: LocalDate): List<LastEaten> {
    val last = MealPlan.date.max()
    return MealPlan.select(MealPlan.recipeId, last)
        .where { (MealPlan.householdId eq householdId) and MealPlan.recipeId.isNotNull() and eaten(today) }
        .groupBy(MealPlan.recipeId)
        .map { LastEaten(it[MealPlan.recipeId]!!, it[last]!!.toString()) }
}

private fun JdbcTransaction.toMeals(rows: List<ResultRow>): List<MealDto> {
    val recipeIds = rows.mapNotNull { it[MealPlan.recipeId] }.distinct()
    val covers = if (recipeIds.isEmpty()) emptyMap() else RecipePhotos.selectAll()
        .where { RecipePhotos.recipeId inList recipeIds }.orderBy(RecipePhotos.position to SortOrder.ASC)
        .groupBy({ it[RecipePhotos.recipeId] }, { it[RecipePhotos.photoId] })
    val stockIds = rows.mapNotNull { it[MealPlan.stockItemId] }
    val existingStock = if (stockIds.isEmpty()) emptySet() else
        StockItems.select(StockItems.id).where { StockItems.id inList stockIds }.map { it[StockItems.id].value }.toSet()
    val mealIds = rows.map { it[MealPlan.id].value }
    val photos = if (mealIds.isEmpty()) emptyMap() else MealPhotos.selectAll()
        .where { MealPhotos.mealId inList mealIds }.orderBy(MealPhotos.position to SortOrder.ASC)
        .groupBy({ it[MealPhotos.mealId] }, { it[MealPhotos.photoId] })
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
            comment = it[MealPlan.comment],
            photoIds = photos[it[MealPlan.id].value].orEmpty(),
            leftovers = it[MealPlan.leftovers],
            leftoversUnit = it[MealPlan.leftoversUnit],
        )
    }
}

/** Those of [ids] that are still on the plan. */
fun JdbcTransaction.mealsById(householdId: Long, ids: List<Long>): List<MealDto> =
    if (ids.isEmpty()) emptyList() else toMeals(MealPlan.selectAll().where { (MealPlan.householdId eq householdId) and (MealPlan.id inList ids) }.toList())

fun JdbcTransaction.meal(householdId: Long, id: Long) =
    meals(householdId, LocalDate.MIN, LocalDate.MAX, id).singleOrNull() ?: notFound("Meal not found")

/**
 * Everything the recipes planned between [from] and [to] need, scaled to the planned servings
 * and added up per ingredient. Meals from the freezer and meals already eaten are skipped.
 * With [mealIds], only those planned meals count. See [ingredientsFor] for [make].
 */
fun JdbcTransaction.plannedIngredients(
    householdId: Long, from: LocalDate, to: LocalDate, mealIds: Set<Long>? = null, make: Set<Long> = emptySet(),
): List<PlannedIngredient> {
    val planned = MealPlan.join(Recipes, JoinType.INNER, MealPlan.recipeId, Recipes.id)
        .selectAll().where {
            (MealPlan.householdId eq householdId) and MealPlan.date.between(from, to) and
                (MealPlan.done eq false) and MealPlan.recipeId.isNotNull() and MealPlan.stockItemId.isNull()
        }.filter { mealIds == null || it[MealPlan.id].value in mealIds }
        .map { ToCook(it[Recipes.id].value, it[Recipes.name], (it[MealPlan.servings] ?: it[Recipes.servings]).toDouble() / it[Recipes.servings], it[MealPlan.id].value) }
    return ingredientsFor(householdId, planned, make)
}

/** What one recipe needs for [servings] (its own when null). See [ingredientsFor] for [make]. */
fun JdbcTransaction.recipeIngredients(householdId: Long, recipeId: Long, servings: Int?, make: Set<Long>): List<PlannedIngredient> {
    if (servings != null && servings !in 1..1000) badRequest("Servings must be between 1 and 1000")
    val recipe = Recipes.selectAll().where { (Recipes.id eq recipeId) and (Recipes.householdId eq householdId) }.singleOrNull()
        ?: notFound("Recipe not found")
    val scale = (servings ?: recipe[Recipes.servings]).toDouble() / recipe[Recipes.servings]
    return ingredientsFor(householdId, listOf(ToCook(recipeId, recipe[Recipes.name], scale)), make)
}

/** How many times a recipe can come up when adding up what's needed: far more than real plans do. */
private const val MAX_MADE = 2000

/** A recipe to cook, [scale] times what it's written for. */
private data class ToCook(val recipeId: Long, val name: String, val scale: Double, val mealId: Long? = null)

/**
 * The ingredients of [recipes], added up. An ingredient that can be made from one of the recipes in [make] stays in the
 * list, marked as being made, followed by what that recipe needs. Otherwise it's something to buy like any other.
 */
private fun JdbcTransaction.ingredientsFor(householdId: Long, recipes: List<ToCook>, make: Set<Long>): List<PlannedIngredient> {
    if (recipes.isEmpty()) return emptyList()
    val madeRecipe = Recipes.alias("made_recipe")
    val lines = RecipeIngredients.join(Ingredients, JoinType.INNER, RecipeIngredients.ingredientId, Ingredients.id)
        .join(Categories, JoinType.LEFT, Ingredients.categoryId, Categories.id)
        .join(madeRecipe, JoinType.LEFT, RecipeIngredients.madeFromRecipeId, madeRecipe[Recipes.id])
        .selectAll().where { (Ingredients.householdId eq householdId) and (RecipeIngredients.recipeId inList recipes.map { it.recipeId } + make) }
        .orderBy(RecipeIngredients.position to SortOrder.ASC)
        .groupBy { it[RecipeIngredients.recipeId] }
    val stock = StockItems.select(StockItems.ingredientId, StockItems.recipeId).where { StockItems.householdId eq householdId }.toList()
    val stocked = stock.mapNotNull { it[StockItems.ingredientId] }.toSet()
    val stockedRecipes = stock.mapNotNull { it[StockItems.recipeId] }.toSet()

    /** Ingredients that can be made are kept apart by recipe, so each can be made or bought. */
    data class Key(val ingredientId: Long, val dimension: String, val madeFrom: Long?)
    data class Acc(
        val name: String, var amount: Double?, val unit: String?, val cat: String?, val recipes: LinkedHashMap<Long, String>,
        var optional: Boolean, var madeFrom: MadeFrom?, val making: Boolean, val mealIds: LinkedHashSet<Long> = linkedSetOf(),
    )
    val acc = LinkedHashMap<Key, Acc>()

    /** [path] is the recipes this one is being made for: a loop between recipes stops there. */
    var made = 0
    fun add(cook: ToCook, path: Set<Long>) {
        // Each recipe in a recipe can multiply the work, so a few layers could take forever.
        if (++made > MAX_MADE) badRequest("There are too many recipes inside those recipes to add up")
        for (l in lines[cook.recipeId].orEmpty()) {
            val ingId = l[RecipeIngredients.ingredientId]
            val unit = l[RecipeIngredients.unit]
            val amount = l[RecipeIngredients.amount]?.times(cook.scale)
            val from = l[RecipeIngredients.madeFromRecipeId]?.let { id ->
                val servings = l[RecipeIngredients.madeFromServings] ?: l[madeRecipe[Recipes.servings]].toDouble()
                MadeFrom(id, l[madeRecipe[Recipes.name]], servings * cook.scale)
            }
            val making = from != null && from.recipeId in make && from.recipeId !in path
            val key = Key(ingId, Units[unit]?.dimension ?: "count", from?.recipeId)
            val existing = acc[key]
            if (existing == null) {
                acc[key] = Acc(
                    l[Ingredients.name], amount, unit, l.getOrNull(Categories.name), linkedMapOf(cook.recipeId to cook.name),
                    l[RecipeIngredients.optional], from, making,
                )
            } else {
                existing.recipes[cook.recipeId] = cook.name
                existing.optional = existing.optional && l[RecipeIngredients.optional]
                existing.madeFrom = from?.copy(servings = from.servings + existing.madeFrom!!.servings)
                if (amount != null) {
                    existing.amount = (existing.amount ?: 0.0) + (Units.convert(amount, unit, existing.unit) ?: amount)
                }
            }
            cook.mealId?.let { acc.getValue(key).mealIds += it }
            if (making) add(ToCook(from.recipeId, from.name, from.servings / l[madeRecipe[Recipes.servings]], cook.mealId), path + from.recipeId)
        }
    }
    recipes.forEach { add(it, setOf(it.recipeId)) }
    return acc.map { (key, it) ->
        PlannedIngredient(
            key.ingredientId, it.name, it.amount, it.unit, it.cat, it.recipes.values.toList(), it.recipes.keys.toList(),
            key.ingredientId in stocked || key.madeFrom in stockedRecipes, it.optional, it.madeFrom, it.making, it.mealIds.toList(),
        )
    }
}

/** Plans a meal: a recipe, a freezer batch or just a title. Returns its id. */
fun JdbcTransaction.addMeal(householdId: Long, userId: Long?, input: MealInput): Long {
    if (input.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
    if (input.servings != null && input.servings !in 1..100) badRequest("Servings must be between 1 and 100")
    checkText(input.title, input.note, null)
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
        it[done] = input.done
        it[createdBy] = userId
        it[createdAt] = now()
    }.value
}

private fun checkText(title: String?, note: String?, comment: String?) {
    checkLength(title, MAX_NAME, "The title")
    checkLength(note, MAX_TEXT, "The note")
    checkLength(comment, MAX_TEXT, "The comment")
}

fun JdbcTransaction.updateMeal(householdId: Long, id: Long, patch: MealPatch) {
    if (patch.slot != null && patch.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
    if (patch.servings != null && patch.servings !in 1..100) badRequest("Servings must be between 1 and 100")
    checkText(patch.title, patch.note, patch.comment)
    meal(householdId, id)
    patch.photoIds?.let { setMealPhotos(householdId, id, it) }
    val fields = listOf(patch.date, patch.slot, patch.title, patch.servings, patch.note, patch.comment)
    if (fields.all { it == null }) return
    MealPlan.update({ MealPlan.id eq id }) {
        patch.date?.let { d -> it[date] = parseDate(d) }
        patch.slot?.let { s -> it[slot] = s }
        patch.title?.trim()?.takeIf { t -> t.isNotEmpty() }?.let { t -> it[title] = t }
        patch.servings?.let { s -> it[servings] = s }
        patch.note?.let { n -> it[note] = n.trim().ifBlank { null } }
        patch.comment?.let { c -> it[comment] = c.trim().ifBlank { null } }
    }
}

internal fun JdbcTransaction.setMealPhotos(householdId: Long, mealId: Long, photoIds: List<Long>) {
    checkCount(photoIds, MAX_ATTACHED, "photos")
    val ids = photoIds.distinct()
    if (ids.isNotEmpty()) {
        val owned = Photos.select(Photos.id).where { (Photos.id inList ids) and (Photos.householdId eq householdId) }.count()
        if (owned != ids.size.toLong()) badRequest("Unknown photo")
    }
    MealPhotos.deleteWhere { MealPhotos.mealId eq mealId }
    MealPhotos.batchInsert(ids.withIndex()) { (i, p) ->
        this[MealPhotos.mealId] = mealId
        this[MealPhotos.photoId] = p
        this[MealPhotos.position] = i
    }
}

/** Notes what was put away after cooking a meal, adding to anything already put away in the same unit. */
fun JdbcTransaction.recordLeftovers(householdId: Long, mealId: Long, amount: Double, unit: String?) {
    val m = meal(householdId, mealId)
    val total = if (m.leftovers != null && m.leftoversUnit == unit) m.leftovers + amount else amount
    MealPlan.update({ MealPlan.id eq mealId }) {
        it[leftovers] = total
        it[leftoversUnit] = unit
    }
}

/** Moves a meal to [MoveRequest.date], swapping it with the meals in the same slot there if asked. */
fun JdbcTransaction.moveMeal(ctx: Ctx, id: Long, req: MoveRequest) {
    val m = meal(ctx.householdId, id)
    val from = LocalDate.parse(m.date)
    val to = parseDate(req.date)
    if (from == to) return
    val others = if (req.swap) meals(ctx.householdId, to, to).filter { it.slot == m.slot } else emptyList()
    if (others.isNotEmpty()) MealPlan.update({ MealPlan.id inList others.map { it.id } }) { it[date] = from }
    MealPlan.update({ MealPlan.id eq id }) { it[date] = to }
    recordSwap(ctx, listOf(m) + others)
}

/**
 * Marks a meal eaten (or not). Eating a planned freezer batch takes its servings out of the
 * freezer unless [DoneRequest.useStock] is off. Returns true when stock was used.
 */
fun JdbcTransaction.markDone(ctx: Ctx, id: Long, req: DoneRequest, undoes: UndoneEvent? = null): Boolean {
    // Locked, so two phones marking it at once do it once.
    MealPlan.selectAll().where { (MealPlan.id eq id) and (MealPlan.householdId eq ctx.householdId) }.forUpdate().toList()
    val m = meal(ctx.householdId, id)
    if (m.done == req.done) return false
    val used = if (req.done && req.useStock && m.stockItemId != null && !m.stockGone) {
        val batch = getStockItem(ctx.householdId, m.stockItemId)
        val portions = (m.servings ?: 1).toDouble()
        useStock(ctx.householdId, ctx.userId, batch.id, portions)
        UsedBatch(batch, minOf(portions, batch.quantity))
    } else null
    MealPlan.update({ MealPlan.id eq id }) { it[done] = req.done }
    recordMeal(ctx, m, if (req.done) "eaten" else "uneaten", MealEventDetails(used = used, undoes = undoes))
    return used != null
}

fun JdbcTransaction.deleteMeal(ctx: Ctx, id: Long, undoes: UndoneEvent? = null) {
    val mine = (MealPlan.id eq id) and (MealPlan.householdId eq ctx.householdId)
    // Locked, so two phones removing it at once record it once.
    MealPlan.selectAll().where { mine }.forUpdate().singleOrNull() ?: notFound("Meal not found")
    val m = meal(ctx.householdId, id)
    recordMeal(ctx, m, "removed", MealEventDetails(date = m.date, slot = m.slot, meal = m, undoes = undoes))
    MealPlan.deleteWhere { mine }
}
