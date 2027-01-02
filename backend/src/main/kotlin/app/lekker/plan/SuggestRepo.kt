package app.lekker.plan

import app.lekker.auth.Ctx
import app.lekker.core.badRequest
import app.lekker.core.checkTags
import app.lekker.core.conflict
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.RecipeTags
import app.lekker.recipes.Recipes
import app.lekker.stock.StockItems
import app.lekker.stock.StorageLocations
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor

/** Marks the recipes that are a dinner rather than a side, a breakfast or a cake. */
const val DINNER_TAG = "dinner"
private const val DINNER = "dinner"
private const val MAX_NIGHTS = 28

/** Far more recipes, or meals around the nights, than a household has. Each dinner is weighed against every one of them. */
private const val MAX_WEIGHED = 2000

/**
 * Reads what's needed to suggest dinners for the nights asked for. Changes nothing. The function it returns chooses
 * them with [WeekPlanner], which can take a while, so call that after the transaction.
 */
fun JdbcTransaction.suggestMeals(householdId: Long, today: LocalDate, req: SuggestRequest): () -> List<SuggestedMeal> {
    if (req.nights.size > MAX_NIGHTS || req.keep.size > MAX_NIGHTS) badRequest("Plan up to $MAX_NIGHTS nights at a time")
    if (req.favourites !in 0..7) badRequest("Choose between 0 and 7 old favourites")
    if (req.portions !in 1..100) badRequest("Portions must be between 1 and 100")
    req.nights.forEach { checkTags(it.tags) }
    val nights = req.nights.map { n ->
        WeekPlanner.Night(parseDate(n.date), n.kind, n.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet())
    }.distinctBy { it.date }
    if (nights.any { it.date < today }) badRequest("Choose nights from today on")
    if (nights.isEmpty()) return { emptyList() }
    val from = nights.minOf { it.date }.minusDays(WeekPlanner.REPEAT_NIGHTS)
    val to = nights.maxOf { it.date }.plusDays(WeekPlanner.REPEAT_NIGHTS)
    if (from.plusDays(100) < to) badRequest("Those nights are too far apart")

    val recipes = Recipes.selectAll().where { Recipes.householdId eq householdId }.associateBy { it[Recipes.id].value }
    val tags = RecipeTags.join(Recipes, JoinType.INNER, RecipeTags.recipeId, Recipes.id)
        .selectAll().where { Recipes.householdId eq householdId }
        .groupBy({ it[RecipeTags.recipeId] }, { it[RecipeTags.tag] })
    val eaten = MealPlan.select(MealPlan.recipeId, MealPlan.date)
        .where { (MealPlan.householdId eq householdId) and MealPlan.recipeId.isNotNull() and eaten(today) }
        .groupBy({ it[MealPlan.recipeId]!! }, { it[MealPlan.date] }).mapValues { (_, days) -> days.sorted() }
    val stock = StockItems.join(StorageLocations, JoinType.INNER, StockItems.locationId, StorageLocations.id)
        .selectAll().where { (StockItems.householdId eq householdId) and (StorageLocations.kind eq "freezer") and StockItems.unit.isNull() and StockItems.ingredientId.isNull() }
        .associateBy { it[StockItems.id].value }

    val around = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and (MealPlan.date greaterEq from) and (MealPlan.date lessEq to)
    }.toList()
    val taken = around.filter { it[MealPlan.slot] == DINNER }.map { it[MealPlan.date] }.toSet()
    val keep = req.keep.map { parseDate(it.date) to it }
    val fixed = around.take(MAX_WEIGHED).map {
        WeekPlanner.FixedMeal(it[MealPlan.date], it[MealPlan.title], it[MealPlan.recipeId], tags[it[MealPlan.recipeId]].orEmpty())
    }
    val kept = keep.mapNotNull { (date, k) ->
        val recipeId = k.recipeId ?: stock[k.stockItemId]?.get(StockItems.recipeId)
        val name = recipes[recipeId]?.get(Recipes.name) ?: stock[k.stockItemId]?.get(StockItems.name)
        name?.let { WeekPlanner.FixedMeal(date, it, recipeId, tags[recipeId].orEmpty()) }
    }

    val dishes = recipes.filterKeys { DINNER_TAG in tags[it].orEmpty() && it !in req.avoidRecipes }.entries.take(MAX_WEIGHED).map { (id, r) ->
        WeekPlanner.Dish(id, r[Recipes.name], tags[id].orEmpty(), r[Recipes.prepMinutes], r[Recipes.cookMinutes], eaten[id].orEmpty())
    }
    // Portions that planned meals will use, whenever they are, aren't free to suggest.
    val promised = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and (MealPlan.done eq false) and (MealPlan.date greaterEq today) and MealPlan.stockItemId.isNotNull()
    }.groupBy({ it[MealPlan.stockItemId]!! }, { it[MealPlan.servings] ?: 1 }).mapValues { (_, n) -> n.sum() }
    val keptBatches = keep.mapNotNull { it.second.stockItemId }.groupingBy { it }.eachCount()
    val batches = stock.filterKeys { req.freezer && it !in req.avoidStock }.mapNotNull { (id, s) ->
        val left = s[StockItems.quantity] - (promised[id] ?: 0) - (keptBatches[id] ?: 0) * req.portions
        val dinners = floor(left / req.portions).toInt()
        val recipeId = s[StockItems.recipeId]
        if (dinners < 1) null else WeekPlanner.Batch(id, s[StockItems.name], recipeId, tags[recipeId].orEmpty(), dinners, s.addedOn())
    }

    val covers = RecipePhotos.join(Recipes, JoinType.INNER, RecipePhotos.recipeId, Recipes.id)
        .select(RecipePhotos.recipeId, RecipePhotos.photoId).where { Recipes.householdId eq householdId }
        .orderBy(RecipePhotos.position to SortOrder.ASC)
        .groupBy({ it[RecipePhotos.recipeId] }, { it[RecipePhotos.photoId] })

    return {
        val picks = WeekPlanner(dishes, fixed, kept, batches, req.favourites, req.seed)
            .plan(nights.filter { n -> n.date !in taken && n.kind != NightKind.OUT && keep.none { it.first == n.date } })
        picks.map { p ->
            val recipeId = p.dish?.recipeId ?: p.batch?.recipeId
            val days = eaten[recipeId].orEmpty()
            SuggestedMeal(
                date = p.night.date.toString(),
                title = p.dish?.name ?: p.batch!!.name,
                reason = p.reason,
                recipeId = recipeId,
                stockItemId = p.batch?.stockItemId,
                coverPhotoId = covers[recipeId]?.firstOrNull(),
                servings = if (p.batch != null) req.portions else recipes.getValue(p.dish!!.recipeId)[Recipes.servings],
                totalMinutes = p.dish?.let { d -> if (d.prepMinutes == null && d.cookMinutes == null) null else (d.prepMinutes ?: 0) + (d.cookMinutes ?: 0) },
                slowCooked = p.dish?.let(WeekPlanner::isSlowCooked) ?: false,
                lastEaten = days.lastOrNull()?.toString(),
                timesEaten = days.size,
                frozenOn = p.batch?.addedOn?.toString(),
            )
        }
    }
}

private fun ResultRow.addedOn(): LocalDate =
    this[StockItems.addedAt].atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()

/** Plans several dinners at once: all of them, or none if one of the nights has been planned in the meantime. */
fun JdbcTransaction.addMeals(ctx: Ctx, inputs: List<MealInput>) {
    if (inputs.isEmpty()) badRequest("Choose at least one meal")
    if (inputs.size > MAX_NIGHTS) badRequest("Plan up to $MAX_NIGHTS nights at a time")
    val dates = inputs.map { parseDate(it.date) }
    val taken = MealPlan.selectAll().where {
        (MealPlan.householdId eq ctx.householdId) and (MealPlan.date inList dates) and (MealPlan.slot inList inputs.map { it.slot }.distinct())
    }.map { it[MealPlan.date] to it[MealPlan.slot] }.toSet()
    if (inputs.any { (parseDate(it.date) to it.slot) in taken }) conflict("Someone has planned one of these nights since. Go back and try again.")
    inputs.forEach { recordPlanned(ctx, addMeal(ctx.householdId, ctx.userId, it)) }
}
