package app.lekker.usesoon

import app.lekker.core.badRequest
import app.lekker.core.checkName
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.nameForms
import app.lekker.plan.MealPlan
import app.lekker.recipes.RecipeIngredients
import app.lekker.shopping.ItemMemory
import app.lekker.shopping.Purchases
import app.lekker.shopping.Shops
import app.lekker.stock.StockEvents
import app.lekker.stock.StockInput
import app.lekker.stock.StockItems
import app.lekker.stock.StockPatch
import app.lekker.stock.StorageLocations
import app.lekker.stock.addStock
import app.lekker.stock.updateStock
import app.lekker.stock.useStock
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

const val USE_SOON = "use-soon"

/** Things are mentioned from this many days before they're probably past it. */
private const val SOON_DAYS = 3L

/** Shopping this far past its guess has surely been eaten or binned, so it's dropped without asking. */
private const val GIVE_UP_DAYS = 3L

/** The longest anything can be said to keep. */
private const val MAX_KEEP_DAYS = 60

/** Leftovers of any recipe share one keep time, under this name. */
private const val LEFTOVERS = "Leftovers"

internal fun OffsetDateTime.day(): LocalDate = atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()

/** Something with a name and maybe an ingredient, to tell whether two rows are about the same food. */
private class Food(val ingredientId: Long?, name: String, pluralName: String? = null) {
    private val names = listOfNotNull(name, pluralName).map { it.trim().lowercase() }
    private val forms = names.flatMap(::nameForms).toSet()

    infix fun same(other: Food) =
        (ingredientId != null && ingredientId == other.ingredientId) || names.any { it in other.forms } || other.names.any { it in forms }
}

private class KeepTime(val days: Int?, val hidden: Boolean)

/** A planned or eaten meal cooked from fresh, with what it uses. */
private class CookedMeal(val meal: UseSoonMeal, val date: LocalDate, val done: Boolean, val uses: List<Food>)

/** What's probably at home and should be eaten soon, soonest first, and what's hidden from here. */
fun JdbcTransaction.useSoon(householdId: Long, today: LocalDate): UseSoonList {
    val settings = KeepTimes.selectAll().where { KeepTimes.householdId eq householdId }.toList()
    val keeps = settings.associate { it[KeepTimes.nameKey] to KeepTime(it[KeepTimes.days], it[KeepTimes.hidden]) }
    fun keepOf(name: String) = nameForms(name).firstNotNullOfOrNull { keeps[it] }
    val items = (boughtItems(householdId, today, ::keepOf) + fridgeItems(householdId, today, ::keepOf)).filter {
        val soon = today.plusDays(SOON_DAYS)
        LocalDate.parse(it.bestBy) <= soon || (it.covered && LocalDate.parse(it.meal!!.date) <= soon)
    }
    return UseSoonList(
        items.sortedWith(compareBy({ it.bestBy }, { it.name.lowercase() })),
        settings.filter { it[KeepTimes.hidden] }.map { it[KeepTimes.name] }.sortedBy { it.lowercase() },
    )
}

/** The last of each thing bought, unless it has been used up, cooked or put away since. */
private fun JdbcTransaction.boughtItems(householdId: Long, today: LocalDate, keepOf: (String) -> KeepTime?): List<UseSoonItem> {
    val since = now().minusDays(MAX_KEEP_DAYS + GIVE_UP_DAYS + 1)
    val latest = mutableListOf<Pair<Food, ResultRow>>()
    Purchases.join(Shops, JoinType.LEFT, Purchases.shopId, Shops.id)
        .join(Ingredients, JoinType.LEFT, Purchases.ingredientId, Ingredients.id)
        .selectAll().where { (Purchases.householdId eq householdId) and (Purchases.boughtAt greaterEq since) }
        .orderBy(Purchases.boughtAt to SortOrder.DESC, Purchases.id to SortOrder.DESC)
        .limit(2000)
        .forEach { row ->
            val food = Food(row[Purchases.ingredientId], row[Purchases.name], row.getOrNull(Ingredients.pluralName))
            // Buying it again means the last lot has gone.
            if (latest.none { it.first same food }) latest += food to row
        }
    if (latest.isEmpty()) return emptyList()

    val aisles = Categories.selectAll().where { Categories.householdId eq householdId }.associate { it[Categories.id].value to it[Categories.name] }
    val remembered = ItemMemory.select(ItemMemory.nameKey, ItemMemory.categoryId)
        .where { (ItemMemory.householdId eq householdId) and ItemMemory.categoryId.isNotNull() }
        .associate { it[ItemMemory.nameKey] to it[ItemMemory.categoryId] }
    val meals = cookedMeals(householdId, latest.minOf { it.second[Purchases.boughtAt].day() })
    val putAway = StockEvents.selectAll()
        .where { (StockEvents.householdId eq householdId) and (StockEvents.kind eq "added") and (StockEvents.at greaterEq since) }
        .map { Food(null, it[StockEvents.name]) to it[StockEvents.at] }

    return latest.mapNotNull { (food, row) ->
        val name = row[Purchases.name]
        val keep = keepOf(name)
        val snoozed = row[Purchases.snoozedUntil]
        if (row[Purchases.usedAt] != null || keep?.hidden == true || (snoozed != null && snoozed > today)) return@mapNotNull null
        val aisle = aisles[row.getOrNull(Ingredients.categoryId) ?: nameForms(name).firstNotNullOfOrNull { remembered[it] }]
        val days = keep?.days ?: guessKeepDays(name, row[Purchases.note], aisle) ?: return@mapNotNull null
        val bought = row[Purchases.boughtAt].day()
        val bestBy = maxOf(bought.plusDays(days.toLong()), snoozed ?: LocalDate.MIN)
        if (bestBy.plusDays(GIVE_UP_DAYS) < today) return@mapNotNull null
        if (putAway.any { (stored, at) -> at >= row[Purchases.boughtAt] && stored same food }) return@mapNotNull null
        val cooked = meals.filter { m -> m.date >= bought && m.uses.any { it same food } }
        // Like the recipe history: a meal counts as eaten once it's marked done or its day has passed.
        if (cooked.any { it.done || it.date < today }) return@mapNotNull null
        val next = cooked.firstOrNull()
        UseSoonItem(
            source = "shopping",
            id = row[Purchases.id].value,
            name = name,
            ingredientId = row[Purchases.ingredientId],
            since = bought.toString(),
            shopName = row.getOrNull(Shops.name),
            keepDays = days,
            keepName = name,
            bestBy = bestBy.toString(),
            meal = next?.meal,
            covered = next != null && next.date <= bestBy,
        )
    }
}

/** What's in a fridge: leftovers, and anything else we can guess about. These stay until someone uses them. */
private fun JdbcTransaction.fridgeItems(householdId: Long, today: LocalDate, keepOf: (String) -> KeepTime?): List<UseSoonItem> {
    val rows = StockItems.join(StorageLocations, JoinType.INNER, StockItems.locationId, StorageLocations.id)
        .join(Ingredients, JoinType.LEFT, StockItems.ingredientId, Ingredients.id)
        .join(Categories, JoinType.LEFT, Ingredients.categoryId, Categories.id)
        .selectAll().where { (StockItems.householdId eq householdId) and (StorageLocations.kind eq "fridge") }.toList()
    if (rows.isEmpty()) return emptyList()
    val planned = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and (MealPlan.stockItemId inList rows.map { it[StockItems.id].value }) and
            (MealPlan.done eq false) and (MealPlan.date greaterEq today)
    }.orderBy(MealPlan.date to SortOrder.ASC).toList().groupBy { it[MealPlan.stockItemId] }

    return rows.mapNotNull { row ->
        val leftovers = row[StockItems.recipeId] != null
        val keepName = if (leftovers) LEFTOVERS else row[StockItems.name]
        val keep = keepOf(keepName)
        val snoozed = row[StockItems.snoozedUntil]
        if (keep?.hidden == true || (snoozed != null && snoozed > today)) return@mapNotNull null
        val days = keep?.days
            ?: (if (leftovers) LEFTOVER_DAYS else guessKeepDays(row[StockItems.name], row[StockItems.note], row.getOrNull(Categories.name)))
            ?: return@mapNotNull null
        val since = row[StockItems.addedAt].day()
        val bestBy = maxOf(since.plusDays(days.toLong()), snoozed ?: LocalDate.MIN)
        val next = planned[row[StockItems.id].value]?.first()
        UseSoonItem(
            source = "stock",
            id = row[StockItems.id].value,
            name = row[StockItems.name],
            ingredientId = row[StockItems.ingredientId],
            recipeId = row[StockItems.recipeId],
            since = since.toString(),
            keepDays = days,
            keepName = keepName,
            bestBy = bestBy.toString(),
            meal = next?.let(::toMeal),
            covered = next != null && next[MealPlan.date] <= bestBy,
            quantity = row[StockItems.quantity],
            unit = row[StockItems.unit],
        )
    }
}

private fun toMeal(row: ResultRow) = UseSoonMeal(row[MealPlan.id].value, row[MealPlan.title], row[MealPlan.date].toString())

/** Meals cooked from a recipe since [from], soonest first. Ones from the freezer use nothing fresh, and optional ingredients may not go in. */
private fun JdbcTransaction.cookedMeals(householdId: Long, from: LocalDate): List<CookedMeal> {
    val meals = MealPlan.selectAll().where {
        (MealPlan.householdId eq householdId) and (MealPlan.date greaterEq from) and MealPlan.recipeId.isNotNull()
    }.orderBy(MealPlan.date to SortOrder.ASC, MealPlan.id to SortOrder.ASC).filter { it[MealPlan.stockItemId] == null }
    if (meals.isEmpty()) return emptyList()
    val uses = RecipeIngredients.join(Ingredients, JoinType.INNER, RecipeIngredients.ingredientId, Ingredients.id)
        .selectAll().where { (RecipeIngredients.recipeId inList meals.mapNotNull { it[MealPlan.recipeId] }.distinct()) and (RecipeIngredients.optional eq false) }
        .groupBy({ it[RecipeIngredients.recipeId] }, { Food(it[Ingredients.id].value, it[Ingredients.name], it[Ingredients.pluralName]) })
    return meals.map { CookedMeal(toMeal(it), it[MealPlan.date], it[MealPlan.done], uses[it[MealPlan.recipeId]].orEmpty()) }
}

private fun JdbcTransaction.purchase(householdId: Long, id: Long): ResultRow =
    Purchases.selectAll().where { (Purchases.id eq id) and (Purchases.householdId eq householdId) }.singleOrNull() ?: notFound("That's not in your shopping history")

private fun JdbcTransaction.stockRow(householdId: Long, id: Long): ResultRow =
    StockItems.selectAll().where { (StockItems.id eq id) and (StockItems.householdId eq householdId) }.singleOrNull() ?: notFound("Not in stock")

/** Says something has all gone. */
fun JdbcTransaction.markUsedUp(householdId: Long, userId: Long?, source: String, id: Long) {
    if (source == "stock") {
        useStock(householdId, userId, id, stockRow(householdId, id)[StockItems.quantity])
    } else {
        purchase(householdId, id)
        Purchases.update({ Purchases.id eq id }) { it[usedAt] = now() }
    }
}

/** Says something is still fine, so it isn't mentioned again until [until]. */
fun JdbcTransaction.snooze(householdId: Long, source: String, id: Long, until: LocalDate) {
    if (source == "stock") {
        stockRow(householdId, id)
        StockItems.update({ StockItems.id eq id }) { it[snoozedUntil] = until }
    } else {
        purchase(householdId, id)
        Purchases.update({ Purchases.id eq id }) { it[snoozedUntil] = until }
    }
}

/** Moves something to the first freezer, as a new batch when it came from shopping. */
fun JdbcTransaction.freeze(householdId: Long, userId: Long?, source: String, id: Long) {
    val freezer = StorageLocations.selectAll()
        .where { (StorageLocations.householdId eq householdId) and (StorageLocations.kind eq "freezer") }
        .orderBy(StorageLocations.position to SortOrder.ASC, StorageLocations.id to SortOrder.ASC)
        .firstOrNull()?.get(StorageLocations.id)?.value ?: badRequest("Add a freezer on the Freezer page first")
    if (source == "stock") {
        updateStock(householdId, userId, id, StockPatch(locationId = freezer))
    } else {
        val bought = purchase(householdId, id)
        if (bought[Purchases.usedAt] != null) badRequest("${bought[Purchases.name]} has already gone")
        addStock(householdId, userId, StockInput(
            locationId = freezer,
            name = bought[Purchases.name],
            ingredientId = bought[Purchases.ingredientId],
            quantity = bought[Purchases.amount]?.takeIf { it > 0 } ?: 1.0,
            unit = bought[Purchases.unit],
        ))
        markUsedUp(householdId, userId, source, id)
    }
}

/** Remembers how long something keeps, or whether to show it. */
fun JdbcTransaction.setKeepTime(householdId: Long, input: KeepInput) {
    checkName(input.name, "What keeps for that long?")
    val name = input.name.trim()
    if (input.days != null && input.days !in 1..MAX_KEEP_DAYS) badRequest("Days should be between 1 and $MAX_KEEP_DAYS")
    val mine = (KeepTimes.householdId eq householdId) and (KeepTimes.nameKey inList nameForms(name))
    val before = KeepTimes.selectAll().where(mine).firstOrNull()
    val days = input.days ?: before?.get(KeepTimes.days)
    val hidden = input.hidden ?: before?.get(KeepTimes.hidden) ?: false
    KeepTimes.deleteWhere { mine }
    if (days == null && !hidden) return
    KeepTimes.insert {
        it[KeepTimes.householdId] = householdId
        it[nameKey] = name.lowercase().replace(Regex("\\s+"), " ")
        it[KeepTimes.name] = before?.get(KeepTimes.name) ?: name
        it[KeepTimes.days] = days
        it[KeepTimes.hidden] = hidden
    }
}
