package app.lekker.plan

import app.lekker.auth.Ctx
import app.lekker.core.conflict
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.photos.Photos
import app.lekker.recipes.Recipes
import app.lekker.shopping.ItemChange
import app.lekker.shopping.UndoneEvent
import app.lekker.stock.returnStock
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate
import java.time.OffsetDateTime

/** Adds a line to a meal's history, done by [ctx]'s user, and returns its id. [swapOf] is the event of the meal it made way for. */
fun JdbcTransaction.recordMeal(
    ctx: Ctx, meal: MealDto, kind: String, details: MealEventDetails = MealEventDetails(), swapOf: Long? = null, at: OffsetDateTime = now(),
): Long = MealEvents.insertAndGetId {
    it[householdId] = ctx.householdId
    it[mealId] = meal.id
    it[title] = meal.title
    it[recipeId] = meal.recipeId
    it[MealEvents.kind] = kind
    it[userId] = ctx.userId
    it[MealEvents.at] = at
    it[swapEventId] = swapOf
    it[MealEvents.details] = details.copy(via = ctx.via)
}.value

/** Records that a meal was just planned. */
fun JdbcTransaction.recordPlanned(ctx: Ctx, id: Long, undoes: UndoneEvent? = null) {
    val m = meal(ctx.householdId, id)
    recordMeal(ctx, m, "added", MealEventDetails(date = m.date, slot = m.slot, servings = m.servings, done = m.done, undoes = undoes))
}

/** Does [change] to a meal and records what's different about it afterwards, if anything is. */
fun JdbcTransaction.recordingChanges(ctx: Ctx, id: Long, undoes: UndoneEvent? = null, change: () -> Unit) {
    val before = meal(ctx.householdId, id)
    change()
    val after = meal(ctx.householdId, id)
    val changes = mealChanges(before, after)
    if (changes.isNotEmpty()) recordMeal(ctx, after, "changed", MealEventDetails(changes = changes, undoes = undoes))
}

/** What's different about a meal after an edit. */
fun mealChanges(before: MealDto, after: MealDto): List<ItemChange> = buildList {
    fun changed(field: String, from: String?, to: String?) {
        if (from != to) add(ItemChange(field, from, to))
    }
    changed("date", before.date, after.date)
    changed("slot", before.slot, after.slot)
    changed("title", before.title, after.title)
    changed("servings", before.servings?.toString(), after.servings?.toString())
    changed("note", before.note, after.note)
    changed("comment", before.comment, after.comment)
    changed("photos", before.photoIds.joinToString(",").ifEmpty { null }, after.photoIds.joinToString(",").ifEmpty { null })
}

/** Everything that has happened to a meal that's still on the plan, newest first. */
fun JdbcTransaction.mealHistory(householdId: Long, id: Long): List<MealEventDto> {
    meal(householdId, id)
    return events().where { (MealEvents.householdId eq householdId) and (MealEvents.mealId eq id) }.newestFirst().map { it.toDto() }
}

/** What happened on the household's plan in the last [HISTORY_DAYS] days, newest first, including to meals that are gone. A swap is one line. */
fun JdbcTransaction.planHistory(householdId: Long): List<MealEventDto> {
    val rows = events().where { (MealEvents.householdId eq householdId) and (MealEvents.at greaterEq now().minusDays(HISTORY_DAYS)) }
        .newestFirst().limit(HISTORY_LIMIT).toList()
    val undoable = undoableMealEvents(householdId, rows.map { it.toEvent() })
    return rows.filter { it[MealEvents.swapEventId] == null }.map { it.toDto().copy(canUndo = it[MealEvents.id].value in undoable) }
}

/** Two weeks, the same as the shopping lists' history. Everything older is only in the database. */
private const val HISTORY_DAYS = 14L
private const val HISTORY_LIMIT = 500

/** The parts of an event that decide whether it can be undone. */
private class MealEvent(val id: Long, val mealId: Long, val kind: String, val swapOf: Long?, val at: OffsetDateTime, val details: MealEventDetails) {
    val fields = details.changes.map { it.field }.toSet()
    fun undone() = UndoneEvent(id, kind, at.iso())
}

private fun ResultRow.toEvent() = MealEvent(
    this[MealEvents.id].value, this[MealEvents.mealId], this[MealEvents.kind], this[MealEvents.swapEventId], this[MealEvents.at], this[MealEvents.details],
)

/**
 * The ids of those [events] that can be undone: nothing that happened to the meal since may be lost by it, and a swap
 * can only be undone whole. For each meal, [events] should have everything that came after the ones asked about.
 */
private fun JdbcTransaction.undoableMealEvents(householdId: Long, events: List<MealEvent>): Set<Long> {
    val meals = mealsById(householdId, events.map { it.mealId }.distinct()).associateBy { it.id }
    val alone = events.groupBy { it.mealId }.flatMap { (mealId, own) ->
        own.filter { e -> canUndo(e, own.filter { it.id > e.id }, meals[mealId]) }.map { it.id }
    }.toSet()
    val stuck = events.filter { it.id !in alone }.mapNotNull { it.swapOf }.toSet()
    return alone - stuck
}

/** [meal] is null when it's gone. */
private fun canUndo(event: MealEvent, later: List<MealEvent>, meal: MealDto?): Boolean {
    fun since(vararg kinds: String) = later.any { it.kind in kinds }
    return when (event.kind) {
        // How it went is worth keeping, so it has to be taken off the plan on purpose.
        "added" -> meal != null && meal.done == event.details.done && meal.comment == null && meal.photoIds.isEmpty() &&
            meal.leftovers == null && !since("added", "removed")
        "eaten" -> meal?.done == true && !since("eaten", "uneaten", "removed")
        "uneaten" -> meal?.done == false && !since("eaten", "uneaten", "removed")
        "removed" -> meal == null && later.isEmpty() && event.details.meal != null
        else -> meal != null && event.fields.isNotEmpty() && !since("removed") && later.none { it.fields.any(event.fields::contains) }
    }
}

/** Does the opposite of an event in the history, which goes in the history too. Returns whether it changed what's in the freezer. */
fun JdbcTransaction.undoMealEvent(ctx: Ctx, eventId: Long): Boolean {
    val householdId = ctx.householdId
    fun find(id: Long) = MealEvents.selectAll().where { (MealEvents.id eq id) and (MealEvents.householdId eq householdId) }
    val asked = find(eventId).singleOrNull() ?: notFound("That's not in the history")
    // Locked, so two phones undoing it at once do it once.
    val event = find(asked[MealEvents.swapEventId] ?: eventId).forUpdate().single().toEvent()
    val swapped = MealEvents.selectAll().where { MealEvents.swapEventId eq event.id }.orderBy(MealEvents.id to SortOrder.ASC).map { it.toEvent() }
    val mealIds = (swapped + event).map { it.mealId }
    MealPlan.selectAll().where { (MealPlan.id inList mealIds) and (MealPlan.householdId eq householdId) }
        .orderBy(MealPlan.id to SortOrder.ASC).forUpdate().toList()
    val since = MealEvents.selectAll().where { (MealEvents.mealId inList mealIds) and (MealEvents.id greaterEq event.id) }.map { it.toEvent() }
    if (event.id !in undoableMealEvents(householdId, since)) conflict("This can't be undone any more, as the meal has changed since")
    val used = event.details.used
    when (event.kind) {
        "added" -> deleteMeal(ctx, event.mealId, event.undone())
        "eaten" -> {
            used?.let { returnStock(householdId, ctx.userId, it.batch, it.quantity) }
            MealPlan.update({ MealPlan.id eq event.mealId }) { it[done] = false }
            recordMeal(ctx, meal(householdId, event.mealId), "uneaten", MealEventDetails(used = used, undoes = event.undone()))
        }
        // Only takes from the freezer what was put back there.
        "uneaten" -> markDone(ctx, event.mealId, DoneRequest(useStock = used != null), event.undone())
        "removed" -> putBack(ctx, event.details.meal!!, event.undone())
        else -> if (swapped.isEmpty()) recordingChanges(ctx, event.mealId, event.undone()) { revert(householdId, event) } else {
            val before = (listOf(event) + swapped).map { it to meal(householdId, it.mealId) }
            before.forEach { (e, _) -> revert(householdId, e) }
            recordSwap(ctx, before.map { it.second }, event.undone())
        }
    }
    return used != null
}

/** Records that the first meal of [before] was moved and the rest went the other way, given how they all were. */
fun JdbcTransaction.recordSwap(ctx: Ctx, before: List<MealDto>, undoes: UndoneEvent? = null) {
    val at = now()
    var first: Long? = null
    for (old in before) {
        val new = meal(ctx.householdId, old.id)
        val others = if (first == null) before.drop(1) else before.take(1)
        val details = MealEventDetails(changes = mealChanges(old, new), swappedWith = others.map { it.title }, undoes = undoes)
        val id = recordMeal(ctx, new, "changed", details, swapOf = first, at = at)
        if (first == null) first = id
    }
}

/** Puts a removed meal back as it was, under its old id so its history carries on. */
private fun JdbcTransaction.putBack(ctx: Ctx, old: MealDto, undoes: UndoneEvent) {
    val householdId = ctx.householdId
    val planned = MealEvents.selectAll().where { (MealEvents.mealId eq old.id) and (MealEvents.kind eq "added") }
        .orderBy(MealEvents.id to SortOrder.ASC).firstOrNull()
    // Its recipe may have been deleted in the meantime.
    val recipe = old.recipeId?.takeIf { r -> Recipes.selectAll().where { (Recipes.id eq r) and (Recipes.householdId eq householdId) }.any() }
    MealPlan.insert {
        it[id] = old.id
        it[MealPlan.householdId] = householdId
        it[date] = LocalDate.parse(old.date)
        it[slot] = old.slot
        it[title] = old.title
        it[recipeId] = recipe
        it[stockItemId] = old.stockItemId
        it[servings] = old.servings
        it[note] = old.note
        it[done] = old.done
        it[comment] = old.comment
        it[leftovers] = old.leftovers
        it[leftoversUnit] = old.leftoversUnit
        it[createdBy] = planned?.get(MealEvents.userId)
        it[createdAt] = planned?.get(MealEvents.at) ?: now()
    }
    setMealPhotos(householdId, old.id, existingPhotos(householdId, old.photoIds))
    recordPlanned(ctx, old.id, undoes)
}

/** Sets what an event changed back to what it was. */
private fun JdbcTransaction.revert(householdId: Long, event: MealEvent) {
    val was = event.details.changes.associateBy { it.field }
    if (was.keys != setOf("photos")) MealPlan.update({ MealPlan.id eq event.mealId }) {
        was["date"]?.from?.let { d -> it[date] = LocalDate.parse(d) }
        was["slot"]?.from?.let { s -> it[slot] = s }
        was["title"]?.from?.let { t -> it[title] = t }
        was["servings"]?.let { c -> it[servings] = c.from?.toInt() }
        was["note"]?.let { c -> it[note] = c.from }
        was["comment"]?.let { c -> it[comment] = c.from }
    }
    was["photos"]?.let { c -> setMealPhotos(householdId, event.mealId, existingPhotos(householdId, c.from?.split(",")?.map(String::toLong).orEmpty())) }
}

private fun JdbcTransaction.existingPhotos(householdId: Long, ids: List<Long>): List<Long> {
    if (ids.isEmpty()) return ids
    val there = Photos.select(Photos.id).where { (Photos.id inList ids) and (Photos.householdId eq householdId) }.map { it[Photos.id].value }.toSet()
    return ids.filter { it in there }
}

private fun events() = MealEvents.join(Users, JoinType.LEFT, MealEvents.userId, Users.id).selectAll()

private fun Query.newestFirst() = orderBy(MealEvents.at to SortOrder.DESC, MealEvents.id to SortOrder.DESC)

private fun ResultRow.toDto() = MealEventDto(
    id = this[MealEvents.id].value,
    mealId = this[MealEvents.mealId],
    kind = this[MealEvents.kind],
    by = getOrNull(Users.displayName),
    at = this[MealEvents.at].iso(),
    title = this[MealEvents.title],
    details = this[MealEvents.details],
)
