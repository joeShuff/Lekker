package app.lekker.rebuy

import app.lekker.core.badRequest
import app.lekker.core.checkName
import app.lekker.core.day
import app.lekker.core.now
import app.lekker.ingredients.nameForms
import app.lekker.shopping.Purchases
import app.lekker.shopping.ShoppingItems
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.LocalDate

/** How far back habits are looked for: long enough for things bought every few months. */
private const val LOOK_BACK_DAYS = 400L

/** The longest something can be put off for. */
private const val MAX_SNOOZE_DAYS = 90

/** One thing, whichever way it was spelled each time, with its purchases newest first. */
private class Bought {
    val ingredientIds = mutableSetOf<Long>()
    val forms = mutableSetOf<String>()
    val purchases = mutableListOf<ResultRow>()
}

/** What the household buys regularly, is about due and isn't on a list yet, most overdue first. Also what's hidden from here. */
fun JdbcTransaction.rebuyList(householdId: Long, today: LocalDate): RebuyList {
    val choices = RebuyChoices.selectAll().where { RebuyChoices.householdId eq householdId }.toList()
    val quiet = choices.filter { c -> c[RebuyChoices.hidden] || c[RebuyChoices.snoozedUntil]?.let { it > today } == true }
        .flatMap { nameForms(it[RebuyChoices.name]) }.toSet()
    val toBuy = ShoppingItems.select(ShoppingItems.name, ShoppingItems.ingredientId)
        .where { (ShoppingItems.householdId eq householdId) and ShoppingItems.checkedAt.isNull() }.toList()
    val listedNames = toBuy.flatMap { nameForms(it[ShoppingItems.name]) }.toSet()
    val listedIngredients = toBuy.mapNotNull { it[ShoppingItems.ingredientId] }.toSet()

    val items = boughtThings(householdId).mapNotNull { thing ->
        if (thing.forms.any { it in quiet || it in listedNames } || thing.ingredientIds.any { it in listedIngredients }) return@mapNotNull null
        val habit = findHabit(thing.purchases.map { it[Purchases.boughtAt].day() })?.takeIf { it.isDue(today) } ?: return@mapNotNull null
        val last = thing.purchases.first()
        val amounts = thing.purchases.take(3).map { it[Purchases.amount] to it[Purchases.unit] }.distinct()
        RebuyItem(
            name = last[Purchases.name],
            ingredientId = last[Purchases.ingredientId],
            amount = amounts.singleOrNull()?.first,
            unit = amounts.singleOrNull()?.second,
            everyDays = habit.everyDays,
            lastBought = habit.last.toString(),
            daysSince = habit.daysSince(today),
            snoozeDays = (habit.everyDays / 4).coerceIn(2, 14),
        )
    }
    return RebuyList(
        items.sortedWith(compareByDescending<RebuyItem> { it.daysSince.toDouble() / it.everyDays }.thenBy { it.name.lowercase() }),
        choices.filter { it[RebuyChoices.hidden] }.map { it[RebuyChoices.name] }.sortedBy { it.lowercase() },
    )
}

/** Purchases put together by what they were of: the same ingredient, or the same name in the singular or plural. */
private fun JdbcTransaction.boughtThings(householdId: Long): List<Bought> {
    val things = mutableListOf<Bought>()
    val byIngredient = mutableMapOf<Long, Bought>()
    val byForm = mutableMapOf<String, Bought>()
    Purchases.select(Purchases.name, Purchases.ingredientId, Purchases.amount, Purchases.unit, Purchases.boughtAt)
        .where { (Purchases.householdId eq householdId) and (Purchases.boughtAt greaterEq now().minusDays(LOOK_BACK_DAYS)) }
        .orderBy(Purchases.boughtAt to SortOrder.DESC, Purchases.id to SortOrder.DESC)
        .forEach { row ->
            val ingredientId = row[Purchases.ingredientId]
            val forms = nameForms(row[Purchases.name])
            val thing = ingredientId?.let { byIngredient[it] } ?: forms.firstNotNullOfOrNull { byForm[it] } ?: Bought().also { things += it }
            thing.purchases += row
            thing.forms += forms
            forms.forEach { byForm.putIfAbsent(it, thing) }
            if (ingredientId != null) {
                thing.ingredientIds += ingredientId
                byIngredient.putIfAbsent(ingredientId, thing)
            }
        }
    return things
}

/** Says something isn't needed yet, so it isn't suggested again until [days] from now. */
fun JdbcTransaction.snoozeRebuy(householdId: Long, name: String, days: Int) {
    if (days !in 1..MAX_SNOOZE_DAYS) badRequest("Days should be between 1 and $MAX_SNOOZE_DAYS")
    choose(householdId, name, until = now().day().plusDays(days.toLong()), hide = false)
}

/** Stops suggesting something, or starts again. */
fun JdbcTransaction.hideRebuy(householdId: Long, name: String, hidden: Boolean) = choose(householdId, name, until = null, hide = hidden)

/** Replaces whatever was said about [name] before. */
private fun JdbcTransaction.choose(householdId: Long, name: String, until: LocalDate?, hide: Boolean) {
    checkName(name, "What shouldn't be suggested?")
    RebuyChoices.deleteWhere { (RebuyChoices.householdId eq householdId) and (nameKey inList nameForms(name)) }
    if (until == null && !hide) return
    RebuyChoices.insert {
        it[RebuyChoices.householdId] = householdId
        it[nameKey] = name.trim().lowercase().replace(Regex("\\s+"), " ")
        it[RebuyChoices.name] = name.trim()
        it[snoozedUntil] = until
        it[hidden] = hide
    }
}
