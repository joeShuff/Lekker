package app.lekker.shopping

import app.lekker.auth.Ctx
import app.lekker.core.MAX_BATCH
import app.lekker.core.MAX_NAME
import app.lekker.core.MAX_TEXT
import app.lekker.core.badRequest
import app.lekker.core.checkAmount
import app.lekker.core.checkCount
import app.lekker.core.checkLength
import app.lekker.core.checkName
import app.lekker.core.checkTags
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.findIngredientByName
import app.lekker.ingredients.nameForms
import app.lekker.ingredients.requireCategory
import app.lekker.recipes.Recipes
import app.lekker.units.IngredientLineParser
import app.lekker.units.Units
import org.jetbrains.exposed.v1.core.Alias
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Duration
import java.time.OffsetDateTime
import kotlin.math.pow

private val addedByUser: Alias<Users> = Users.alias("added_by_user")
private val checkedByUser: Alias<Users> = Users.alias("checked_by_user")

/** Identifies "the same thing" across trips: the linked ingredient, or the name. */
fun itemKey(ingredientId: Long?, name: String) = ingredientId?.let { "i:$it" } ?: "n:${name.trim().lowercase()}"

private fun String?.clean() = this?.trim()?.ifBlank { null }

fun JdbcTransaction.requireList(householdId: Long, listId: Long): ResultRow =
    ShoppingLists.selectAll().where { (ShoppingLists.id eq listId) and (ShoppingLists.householdId eq householdId) }
        .singleOrNull() ?: notFound("List not found")

/** Every household starts with one list. */
fun JdbcTransaction.seedShopping(householdId: Long) {
    ShoppingLists.insert {
        it[ShoppingLists.householdId] = householdId
        it[name] = "Shopping"
        it[position] = 0
        it[createdAt] = now()
    }
    seedCommonItems(householdId)
}

fun JdbcTransaction.listSummaries(householdId: Long): List<ShoppingListSummary> {
    val lists = ShoppingLists.selectAll().where { ShoppingLists.householdId eq householdId }
        .orderBy(ShoppingLists.position to SortOrder.ASC, ShoppingLists.id to SortOrder.ASC).toList()
    val c = ShoppingItems.id.count()
    val counts = ShoppingItems.select(ShoppingItems.listId, ShoppingItems.priority, c)
        .where { (ShoppingItems.householdId eq householdId) and ShoppingItems.checkedAt.isNull() }
        .groupBy(ShoppingItems.listId, ShoppingItems.priority)
        .map { Triple(it[ShoppingItems.listId], it[ShoppingItems.priority], it[c].toInt()) }
    return lists.map { l ->
        val id = l[ShoppingLists.id].value
        val mine = counts.filter { it.first == id }
        ShoppingListSummary(id, l[ShoppingLists.name], l[ShoppingLists.shopId], mine.sumOf { it.third }, mine.filter { it.second == "urgent" }.sumOf { it.third })
    }
}

private fun JdbcTransaction.itemRows(where: org.jetbrains.exposed.v1.core.Op<Boolean>): List<ShoppingItemDto> {
    val effectiveCategory = Categories.alias("cat")
    val rows = ShoppingItems
        .join(Ingredients, JoinType.LEFT, ShoppingItems.ingredientId, Ingredients.id)
        .join(Recipes, JoinType.LEFT, ShoppingItems.recipeId, Recipes.id) { Recipes.householdId eq ShoppingItems.householdId }
        .join(addedByUser, JoinType.LEFT, ShoppingItems.addedBy, addedByUser[Users.id])
        .join(checkedByUser, JoinType.LEFT, ShoppingItems.checkedBy, checkedByUser[Users.id])
        .selectAll().where(where).toList()
    val ids = rows.map { it[ShoppingItems.id].value }
    val tags = if (ids.isEmpty()) emptyMap() else ShoppingItemTags.selectAll().where { ShoppingItemTags.itemId inList ids }
        .groupBy({ it[ShoppingItemTags.itemId] }, { it[ShoppingItemTags.tag] })
    val catIds = rows.mapNotNull { it[ShoppingItems.categoryId] ?: it.getOrNull(Ingredients.categoryId) }.distinct()
    val catNames = if (catIds.isEmpty()) emptyMap() else effectiveCategory.selectAll()
        .where { effectiveCategory[Categories.id] inList catIds }
        .associate { it[effectiveCategory[Categories.id]].value to it[effectiveCategory[Categories.name]] }
    return rows.map {
        val id = it[ShoppingItems.id].value
        val cat = it[ShoppingItems.categoryId] ?: it.getOrNull(Ingredients.categoryId)
        ShoppingItemDto(
            id = id,
            listId = it[ShoppingItems.listId],
            name = it[ShoppingItems.name],
            ingredientId = it[ShoppingItems.ingredientId],
            amount = it[ShoppingItems.amount],
            unit = it[ShoppingItems.unit],
            note = it[ShoppingItems.note],
            priority = it[ShoppingItems.priority],
            checkIfNeeded = it[ShoppingItems.checkIfNeeded],
            tags = tags[id]?.sorted() ?: emptyList(),
            categoryId = cat,
            categoryName = cat?.let { c -> catNames[c] },
            recipeId = it[ShoppingItems.recipeId],
            recipeName = it.getOrNull(Recipes.name),
            addedBy = it.getOrNull(addedByUser[Users.displayName]),
            createdAt = it[ShoppingItems.createdAt].iso(),
            checkedAt = it[ShoppingItems.checkedAt]?.iso(),
            checkedBy = it.getOrNull(checkedByUser[Users.displayName]),
        )
    }
}

fun JdbcTransaction.getItem(householdId: Long, id: Long): ShoppingItemDto =
    itemRows((ShoppingItems.id eq id) and (ShoppingItems.householdId eq householdId)).singleOrNull() ?: notFound("Item not found")

fun JdbcTransaction.listDetail(householdId: Long, listId: Long, shopOverride: Long?): ShoppingListDetail {
    val list = requireList(householdId, listId)
    requireShop(householdId, shopOverride)
    forgetOldTicks(listId)
    val shopId = shopOverride ?: list[ShoppingLists.shopId]
    val order = shopId?.let { shopOrder(it) } ?: ShopOrder.EMPTY
    val catPositions = Categories.selectAll().where { Categories.householdId eq householdId }
        .associate { it[Categories.id].value to it[Categories.position] }

    val unchecked = itemRows((ShoppingItems.listId eq listId) and ShoppingItems.checkedAt.isNull())
    val sorted = if (order.learned) {
        unchecked.sortedWith(compareBy<ShoppingItemDto>({
            order.itemScores[itemKey(it.ingredientId, it.name)]
                ?: it.categoryId?.let { c -> order.categoryScores[c] }
                ?: (2.0 + (it.categoryId?.let { c -> catPositions[c] } ?: 999) * 0.001)
        }, { it.name.lowercase() }))
    } else {
        unchecked.sortedWith(compareBy({ it.categoryId?.let { c -> catPositions[c] } ?: Int.MAX_VALUE }, { it.name.lowercase() }))
    }
    val since = now().minusDays(14)
    val recent = itemRows((ShoppingItems.listId eq listId) and (ShoppingItems.checkedAt greater since))
        .sortedByDescending { it.checkedAt }.take(60)
    return ShoppingListDetail(listId, list[ShoppingLists.name], list[ShoppingLists.shopId], shopId, order.learned, sorted, recent)
}

/** The aisle this name was last filed under, so free-text items remember where they go. */
private fun JdbcTransaction.rememberedCategory(householdId: Long, name: String): Long? {
    // "semi-skimmed milk" falls back to "skimmed milk", then "milk".
    val words = name.trim().lowercase().split(Regex("\\s+"))
    val candidates = words.indices.flatMap { nameForms(words.drop(it).joinToString(" ")) }
    val found = ItemMemory.select(ItemMemory.nameKey, ItemMemory.categoryId)
        .where { (ItemMemory.householdId eq householdId) and (ItemMemory.nameKey inList candidates) and ItemMemory.categoryId.isNotNull() }
        .associate { it[ItemMemory.nameKey] to it[ItemMemory.categoryId] }
    return candidates.firstNotNullOfOrNull { found[it] }
}

/** Suggestion scores halve over this many days, so what's bought lately comes first. */
const val SCORE_HALF_LIFE_DAYS = 30.0

/** [score] as it was at [since], decayed to [at]. */
fun decayedScore(score: Double, since: OffsetDateTime, at: OffsetDateTime = now()): Double {
    val days = Duration.between(since, at).toMillis().coerceAtLeast(0) / 86_400_000.0
    return score * 0.5.pow(days / SCORE_HALF_LIFE_DAYS)
}

/**
 * Remembers [name], that it was bought when [used], and optionally which aisle it belongs in. Bought
 * at [at], which may be long ago: it then counts for as little as if it had been remembered at the time.
 * Returns the name's memory key.
 */
fun JdbcTransaction.remember(householdId: Long, name: String, categoryId: Long? = null, used: Boolean = false, at: OffsetDateTime = now()): String {
    // "courgettes" counts as the "courgette" the household already has, rather than a second suggestion.
    val forms = nameForms(name)
    val known = ItemMemory.selectAll()
        .where { (ItemMemory.householdId eq householdId) and (ItemMemory.nameKey inList forms) }
        .associateBy { it[ItemMemory.nameKey] }
    val key = forms.firstOrNull { it in known } ?: name.trim().lowercase()
    val row = known[key]
    if (row != null) {
        if (!used && categoryId == null) return key
        ItemMemory.update({ (ItemMemory.householdId eq householdId) and (ItemMemory.nameKey eq key) }) {
            if (used) {
                val latest = maxOf(row[ItemMemory.lastUsed], at)
                it[uses] = ItemMemory.uses + 1
                it[score] = decayedScore(row[ItemMemory.score], row[ItemMemory.lastUsed], latest) + decayedScore(1.0, at, latest)
                it[lastUsed] = latest
            }
            if (categoryId != null) it[ItemMemory.categoryId] = categoryId
        }
    } else {
        ItemMemory.insert {
            it[ItemMemory.householdId] = householdId
            it[nameKey] = key
            it[ItemMemory.name] = name.trim()
            it[ItemMemory.categoryId] = categoryId
            it[uses] = if (used) 1 else 0
            it[score] = if (used) 1.0 else 0.0
            it[lastUsed] = at
        }
    }
    return key
}

/** Takes back one use of [name], counted at [usedAt], as if it was never bought. */
fun JdbcTransaction.forgetUse(householdId: Long, name: String, usedAt: OffsetDateTime) {
    val rows = ItemMemory.selectAll()
        .where { (ItemMemory.householdId eq householdId) and (ItemMemory.nameKey inList nameForms(name)) }
        .associateBy { it[ItemMemory.nameKey] }
    val row = nameForms(name).firstNotNullOfOrNull { rows[it] } ?: return
    ItemMemory.update({ (ItemMemory.householdId eq householdId) and (ItemMemory.nameKey eq row[ItemMemory.nameKey]) }) {
        it[uses] = (row[ItemMemory.uses] - 1).coerceAtLeast(0)
        it[score] = (row[ItemMemory.score] - decayedScore(1.0, usedAt, row[ItemMemory.lastUsed])).coerceAtLeast(0.0)
    }
}

/** How many note-and-tags variants each item keeps. */
private const val VARIANTS_KEPT = 3

/** Remembers that [name] went on a list with this note and these tags, to offer them again next time. */
private fun JdbcTransaction.rememberVariant(householdId: Long, name: String, note: String?, tags: List<String>) {
    val cleanTags = normaliseTags(tags).sorted()
    if (note == null && cleanTags.isEmpty()) return
    val key = remember(householdId, name)
    val mine = (ItemMemoryVariants.householdId eq householdId) and (ItemMemoryVariants.nameKey eq key)
    val existing = ItemMemoryVariants.selectAll().where { mine }
        .firstOrNull { it[ItemMemoryVariants.note] == note && it[ItemMemoryVariants.tags] == cleanTags }
    if (existing != null) {
        ItemMemoryVariants.update({ ItemMemoryVariants.id eq existing[ItemMemoryVariants.id] }) { it[lastUsed] = now() }
    } else {
        ItemMemoryVariants.insert {
            it[ItemMemoryVariants.householdId] = householdId
            it[nameKey] = key
            it[ItemMemoryVariants.note] = note
            it[ItemMemoryVariants.tags] = cleanTags
            it[lastUsed] = now()
        }
    }
    val stale = ItemMemoryVariants.select(ItemMemoryVariants.id).where { mine }
        .orderBy(ItemMemoryVariants.lastUsed to SortOrder.DESC).drop(VARIANTS_KEPT).map { it[ItemMemoryVariants.id] }
    if (stale.isNotEmpty()) ItemMemoryVariants.deleteWhere { ItemMemoryVariants.id inList stale }
}

private fun normaliseTags(tags: List<String>) = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

fun JdbcTransaction.setTags(itemId: Long, tags: List<String>) {
    ShoppingItemTags.deleteWhere { ShoppingItemTags.itemId eq itemId }
    ShoppingItemTags.batchInsert(normaliseTags(tags)) {
        this[ShoppingItemTags.itemId] = itemId
        this[ShoppingItemTags.tag] = it
    }
}

/**
 * Adds an item to a list. If the list already has the same thing unticked, the amounts are
 * added together. Otherwise it's a new row with only the note and tags given here: an old
 * ticked row for it stays as it was, so its extras don't come back uninvited.
 *
 * A bulk stored ingredient that a recipe adds waits under "Check if needed". Added by hand it's
 * simply to buy, as whoever wrote it down knows it has run out.
 */
fun JdbcTransaction.addItem(ctx: Ctx, listId: Long, input: ShoppingItemInput): Long {
    val householdId = ctx.householdId
    requireList(householdId, listId)
    forgetOldTicks(listId)
    var name = input.name.clean()
    var amount = input.amount
    var unit = input.unit
    var note = input.note.clean()
    if (name == null && input.text.clean() == null && input.ingredientId != null) {
        name = Ingredients.select(Ingredients.name)
            .where { (Ingredients.id eq input.ingredientId) and (Ingredients.householdId eq householdId) }
            .singleOrNull()?.get(Ingredients.name) ?: badRequest("Unknown ingredient")
    }
    if (name == null) {
        val text = input.text.clean() ?: badRequest("What do you want to add?")
        val parsed = IngredientLineParser.parse(text)
        name = parsed.name
        amount = amount ?: parsed.amount
        unit = unit ?: parsed.unit
        note = note ?: parsed.note
    }
    if (!Units.isValid(unit)) badRequest("Unknown unit $unit")
    checkLength(name, MAX_NAME, "The name")
    checkLength(note, MAX_TEXT, "The note")
    checkAmount(amount)
    checkTags(input.tags)
    checkCount(input.mealIds, MAX_BATCH, "meals")
    if (input.recipeId != null && Recipes.selectAll().where { (Recipes.id eq input.recipeId) and (Recipes.householdId eq householdId) }.empty()) {
        badRequest("Unknown recipe")
    }
    val priority = input.priority ?: "normal"
    if (priority !in PRIORITIES) badRequest("Priority must be normal, urgent or optional")

    var ingredientId = input.ingredientId
    if (ingredientId != null) {
        val known = Ingredients.selectAll().where { (Ingredients.id eq ingredientId!!) and (Ingredients.householdId eq householdId) }.any()
        if (!known) badRequest("Unknown ingredient")
    } else {
        ingredientId = findIngredientByName(householdId, name)
    }
    requireCategory(householdId, input.categoryId)
    // An ingredient's own aisle wins; one without an aisle (say, imported) falls back to what the household's list remembers.
    val ingredient = ingredientId?.let { id ->
        Ingredients.select(Ingredients.categoryId, Ingredients.bulkStored).where { Ingredients.id eq id }.single()
    }
    val ingredientHasAisle = ingredient?.get(Ingredients.categoryId) != null
    val checkIfNeeded = input.recipeId != null && ingredient?.get(Ingredients.bulkStored) == true
    val categoryId = input.categoryId ?: if (!ingredientHasAisle) rememberedCategory(householdId, name) else null
    remember(householdId, name, input.categoryId)
    rememberVariant(householdId, name, note, input.tags ?: emptyList())

    // Merge with the same thing if it's still to buy and has the same note and tags. Plain custard and
    // "custard · the posh one #christmas" are different things, so they sit side by side.
    val sameThing = if (ingredientId != null) ShoppingItems.ingredientId eq ingredientId
    else (ShoppingItems.name.lowerCase() inList nameForms(name)) and ShoppingItems.ingredientId.isNull()
    val candidates = ShoppingItems.selectAll().where { (ShoppingItems.listId eq listId) and sameThing and ShoppingItems.checkedAt.isNull() }
        .orderBy(ShoppingItems.updatedAt to SortOrder.DESC).toList()
    val tags = normaliseTags(input.tags ?: emptyList()).toSet()
    val tagsById = if (candidates.isEmpty()) emptyMap() else ShoppingItemTags.selectAll()
        .where { ShoppingItemTags.itemId inList candidates.map { it[ShoppingItems.id].value } }
        .groupBy({ it[ShoppingItemTags.itemId] }, { it[ShoppingItemTags.tag] })
    val existing = candidates.firstOrNull {
        ownNote(it[ShoppingItems.note]) == note?.lowercase() && (tagsById[it[ShoppingItems.id].value]?.toSet() ?: emptySet()) == tags
    }
    val event = ItemEventDetails(amount = amount, unit = unit, wantedFor = wantedFor(householdId, input))
    if (existing != null) {
        val id = existing[ShoppingItems.id].value
        val before = getItem(householdId, id)
        val (newAmount, newUnit) = mergeAmounts(existing[ShoppingItems.amount], existing[ShoppingItems.unit], amount, unit)
        // Amounts that can't be added up (1 can + 400 g) are kept in the note rather than lost.
        val unaddable = amount != null && existing[ShoppingItems.amount] != null &&
            Units.convert(amount, unit, existing[ShoppingItems.unit]) == null
        val extra = if (unaddable) "+ " + listOfNotNull(amountText(amount!!), unit).joinToString(" ") else null
        ShoppingItems.update({ ShoppingItems.id eq id }) {
            it[ShoppingItems.amount] = newAmount
            it[ShoppingItems.unit] = newUnit
            it[updatedAt] = now()
            if (extra != null) it[ShoppingItems.note] = listOfNotNull(existing[ShoppingItems.note], extra).joinToString("; ")
            if (priority == "urgent" || (priority == "normal" && existing[ShoppingItems.priority] == "optional")) it[ShoppingItems.priority] = priority
            if (input.categoryId != null) it[ShoppingItems.categoryId] = input.categoryId
            // Once it's known to be needed, another recipe wanting it doesn't put that in doubt.
            if (!checkIfNeeded) it[ShoppingItems.checkIfNeeded] = false
        }
        recordEvent(ctx, id, "added_more", event.copy(changes = changesSince(householdId, before)))
        return id
    }

    val id = ShoppingItems.insertAndGetId {
        it[ShoppingItems.listId] = listId
        it[ShoppingItems.householdId] = householdId
        it[ShoppingItems.name] = name
        it[ShoppingItems.ingredientId] = ingredientId
        it[ShoppingItems.amount] = amount
        it[ShoppingItems.unit] = unit
        it[ShoppingItems.note] = note
        it[ShoppingItems.priority] = priority
        it[ShoppingItems.checkIfNeeded] = checkIfNeeded
        it[ShoppingItems.categoryId] = categoryId
        it[ShoppingItems.recipeId] = input.recipeId
        it[addedBy] = ctx.userId
        it[createdAt] = now()
        it[updatedAt] = now()
    }.value
    input.tags?.let { setTags(id, it) }
    recordEvent(ctx, id, "added", event)
    return id
}

/** The item still to buy on a list that's called [name], whatever its note and tags. */
fun JdbcTransaction.itemToBuy(householdId: Long, listId: Long, name: String): Long? {
    val ingredientId = findIngredientByName(householdId, name)
    val sameThing = if (ingredientId != null) ShoppingItems.ingredientId eq ingredientId else ShoppingItems.name.lowerCase() inList nameForms(name)
    return ShoppingItems.select(ShoppingItems.id)
        .where { (ShoppingItems.householdId eq householdId) and (ShoppingItems.listId eq listId) and ShoppingItems.checkedAt.isNull() and sameThing }
        .orderBy(ShoppingItems.id).firstOrNull()?.get(ShoppingItems.id)?.value
}

/** An item's note without the "+ 1 can" parts added when amounts couldn't be added up, for comparing. */
private fun ownNote(note: String?) =
    note?.split("; ")?.filterNot { it.startsWith("+ ") }?.joinToString("; ")?.lowercase()?.ifEmpty { null }

private fun amountText(a: Double) = if (a % 1.0 == 0.0) a.toLong().toString() else a.toString()

/** Adds two amounts when their units can be converted; otherwise keeps the existing one. */
fun mergeAmounts(a: Double?, aUnit: String?, b: Double?, bUnit: String?): Pair<Double?, String?> {
    if (a == null) return b to (bUnit ?: aUnit)
    if (b == null) return a to aUnit
    val converted = Units.convert(b, bUnit, aUnit) ?: return a to aUnit
    return (a + converted) to aUnit
}

fun JdbcTransaction.checkItem(ctx: Ctx, id: Long, shopOverride: Long?, learnOrder: Boolean = true) {
    val householdId = ctx.householdId
    val row = ShoppingItems.join(Ingredients, JoinType.LEFT, ShoppingItems.ingredientId, Ingredients.id)
        .join(ShoppingLists, JoinType.INNER, ShoppingItems.listId, ShoppingLists.id)
        .selectAll().where { (ShoppingItems.id eq id) and (ShoppingItems.householdId eq householdId) }
        .singleOrNull() ?: notFound("Item not found")
    if (row[ShoppingItems.checkedAt] != null) return
    requireShop(householdId, shopOverride)
    val at = now()
    // Only the first tick counts when two phones tick the same thing at once.
    val ticked = ShoppingItems.update({ (ShoppingItems.id eq id) and ShoppingItems.checkedAt.isNull() }) {
        it[checkedAt] = at
        it[checkedBy] = ctx.userId
        it[checkIfNeeded] = false
        it[updatedAt] = at
    }
    if (ticked == 0) return
    // A tick made away from the shops is still a purchase, but don't guess that it was at the usual shop.
    val shopId = shopOverride ?: if (learnOrder) row[ShoppingLists.shopId] else null
    recordPurchase(row, ctx.userId, shopId, at)
    val shopName = shopId?.let { id -> Shops.select(Shops.name).where { Shops.id eq id }.singleOrNull()?.get(Shops.name) }
    recordEvent(ctx, id, "ticked", ItemEventDetails(shopName = shopName), at)
    if (!learnOrder || shopId == null) return
    ShopCheckoffs.insert {
        it[ShopCheckoffs.householdId] = householdId
        it[ShopCheckoffs.shopId] = shopId
        it[itemKey] = itemKey(row[ShoppingItems.ingredientId], row[ShoppingItems.name])
        it[categoryId] = row[ShoppingItems.categoryId] ?: row.getOrNull(Ingredients.categoryId)
        // The same moment as on the item, so uncheckItem can find it.
        it[checkedAt] = at
    }
}

/**
 * Puts an item back on the list. Unticked on the same trip, the tick was a slip, so the shop's learned
 * order forgets it. Later than that the item was really bought and is wanted again, so it still counts.
 */
fun JdbcTransaction.uncheckItem(ctx: Ctx, id: Long) {
    val householdId = ctx.householdId
    val row = ShoppingItems.selectAll().where { (ShoppingItems.id eq id) and (ShoppingItems.householdId eq householdId) }
        .singleOrNull() ?: notFound("Item not found")
    val tickedAt = row[ShoppingItems.checkedAt] ?: return
    ShoppingItems.update({ ShoppingItems.id eq id }) {
        it[checkedAt] = null
        it[checkedBy] = null
        it[updatedAt] = now()
    }
    recordEvent(ctx, id, "unticked")
    undoPurchase(householdId, id)
    if (Duration.between(tickedAt, now()) > ShopOrderLearner.TRIP_GAP) return
    val key = itemKey(row[ShoppingItems.ingredientId], row[ShoppingItems.name])
    ShopCheckoffs.deleteWhere {
        (ShopCheckoffs.householdId eq householdId) and (ShopCheckoffs.itemKey eq key) and (ShopCheckoffs.checkedAt eq tickedAt)
    }
}

fun JdbcTransaction.patchItem(ctx: Ctx, id: Long, patch: ShoppingItemPatch) {
    val householdId = ctx.householdId
    val row = ShoppingItems.selectAll().where { (ShoppingItems.id eq id) and (ShoppingItems.householdId eq householdId) }
        .singleOrNull() ?: notFound("Item not found")
    if (patch.priority != null && patch.priority !in PRIORITIES) badRequest("Priority must be normal, urgent or optional")
    if (!Units.isValid(patch.unit)) badRequest("Unknown unit ${patch.unit}")
    if (patch.name != null && patch.name.isBlank()) badRequest("Name can't be empty")
    checkLength(patch.name, MAX_NAME, "The name")
    checkLength(patch.note, MAX_TEXT, "The note")
    checkAmount(patch.amount)
    checkTags(patch.tags)
    patch.listId?.let { requireList(householdId, it) }
    requireCategory(householdId, patch.categoryId)
    val before = getItem(householdId, id)
    val newName = patch.name?.trim()
    ShoppingItems.update({ ShoppingItems.id eq id }) {
        if (newName != null) {
            it[name] = newName
            if (!newName.equals(row[ShoppingItems.name], ignoreCase = true)) it[ingredientId] = findIngredientByName(householdId, newName)
        }
        if (patch.clearAmount) {
            it[amount] = null
            it[unit] = null
        } else {
            patch.amount?.let { a -> it[amount] = a }
            patch.unit?.let { u -> it[unit] = u }
        }
        patch.note?.let { n -> it[note] = n.clean() }
        patch.priority?.let { p -> it[priority] = p }
        patch.checkIfNeeded?.let { c -> it[checkIfNeeded] = c }
        patch.listId?.let { l -> it[listId] = l }
        if (patch.clearCategory) it[categoryId] = null
        patch.categoryId?.let { c -> it[categoryId] = c }
        it[updatedAt] = now()
    }
    // Filing a linked ingredient under an aisle teaches the library too.
    val ingredientId = row[ShoppingItems.ingredientId]
    if (patch.categoryId != null && ingredientId != null) {
        Ingredients.update({ (Ingredients.id eq ingredientId) and (Ingredients.householdId eq householdId) }) {
            it[categoryId] = patch.categoryId
        }
    }
    if (patch.categoryId != null && ingredientId == null) {
        remember(householdId, newName ?: row[ShoppingItems.name], patch.categoryId)
    }
    patch.tags?.let { setTags(id, it) }
    // A note or tags set by hand are offered next time too.
    if (patch.note != null || patch.tags != null) {
        val tags = ShoppingItemTags.select(ShoppingItemTags.tag).where { ShoppingItemTags.itemId eq id }.map { it[ShoppingItemTags.tag] }
        val note = if (patch.note != null) patch.note.clean() else row[ShoppingItems.note]
        rememberVariant(householdId, newName ?: row[ShoppingItems.name], note, tags)
    }
    val changes = changesSince(householdId, before)
    if (changes.isNotEmpty()) recordEvent(ctx, id, "changed", ItemEventDetails(changes = changes))
}

/** Everything the household might add: library ingredients and remembered names, most bought lately first. */
fun JdbcTransaction.suggestions(householdId: Long): List<Suggestion> {
    val at = now()
    val memory = ItemMemory.selectAll().where { ItemMemory.householdId eq householdId }
        .orderBy(ItemMemory.score to SortOrder.DESC).limit(500)
        .associate { it[ItemMemory.nameKey] to Triple(it[ItemMemory.name], it[ItemMemory.uses], decayedScore(it[ItemMemory.score], it[ItemMemory.lastUsed], at)) }
        .toMutableMap()
    val variants = ItemMemoryVariants.selectAll().where { ItemMemoryVariants.householdId eq householdId }
        .orderBy(ItemMemoryVariants.lastUsed to SortOrder.DESC)
        .groupBy({ it[ItemMemoryVariants.nameKey] }, { SuggestionVariant(it[ItemMemoryVariants.note], it[ItemMemoryVariants.tags]) })
    val ingredients = Ingredients.selectAll().where { Ingredients.householdId eq householdId }.map {
        // Memory may hold the plural ("tomatoes") of the ingredient's name ("tomato").
        val key = nameForms(it[Ingredients.name]).firstOrNull { k -> k in memory } ?: it[Ingredients.name].lowercase()
        val (_, uses, score) = memory.remove(key) ?: Triple(null, 0, 0.0)
        Suggestion(it[Ingredients.name], it[Ingredients.id].value, it[Ingredients.categoryId], it[Ingredients.defaultUnit], uses, score, variants[key] ?: emptyList())
    }
    val freeText = memory.map { (key, m) -> Suggestion(m.first, uses = m.second, score = m.third, variants = variants[key] ?: emptyList()) }
    return (ingredients + freeText).sortedWith(compareByDescending<Suggestion> { it.score }.thenBy { it.name.lowercase() })
}

fun JdbcTransaction.shoppingTags(householdId: Long): List<String> =
    ShoppingItemTags.join(ShoppingItems, JoinType.INNER, ShoppingItemTags.itemId, ShoppingItems.id)
        .select(ShoppingItemTags.tag).where { ShoppingItems.householdId eq householdId }
        .withDistinct().map { it[ShoppingItemTags.tag] }.sorted()

fun JdbcTransaction.createList(householdId: Long, input: ShoppingListInput): Long {
    checkName(input.name, "Give the list a name")
    requireShop(householdId, input.shopId)
    val last = ShoppingLists.position.max()
    val next = ShoppingLists.select(last).where { ShoppingLists.householdId eq householdId }.single()[last]?.plus(1) ?: 0
    return ShoppingLists.insertAndGetId {
        it[ShoppingLists.householdId] = householdId
        it[name] = input.name.trim()
        it[shopId] = input.shopId
        it[position] = next
        it[createdAt] = now()
    }.value
}

fun JdbcTransaction.updateList(householdId: Long, id: Long, input: ShoppingListInput) {
    checkName(input.name, "Give the list a name")
    requireList(householdId, id)
    requireShop(householdId, input.shopId)
    ShoppingLists.update({ ShoppingLists.id eq id }) {
        it[name] = input.name.trim()
        it[shopId] = input.shopId
    }
}

/** Deletes a list with its items. Returns its name and how many items were still to buy, or null when it had gone already. */
fun JdbcTransaction.deleteList(householdId: Long, id: Long): Pair<String, Int>? {
    val mine = (ShoppingLists.id eq id) and (ShoppingLists.householdId eq householdId)
    val name = ShoppingLists.selectAll().where { mine }.forUpdate().singleOrNull()?.get(ShoppingLists.name) ?: return null
    val items = ShoppingItems.select(ShoppingItems.id).where { (ShoppingItems.listId eq id) and ShoppingItems.checkedAt.isNull() }.count().toInt()
    ShoppingLists.deleteWhere { mine }
    return name to items
}

/** Ticked items are kept this long, then deleted the next time the list is opened or added to. */
const val TICKED_KEPT_DAYS = 30L

/** Deletes items ticked off this list more than [TICKED_KEPT_DAYS] ago. What was bought stays in [Purchases], and shop order learning keeps its own record. */
private fun JdbcTransaction.forgetOldTicks(listId: Long) {
    val cutoff = now().minusDays(TICKED_KEPT_DAYS)
    ShoppingItems.deleteWhere { (ShoppingItems.listId eq listId) and (ShoppingItems.checkedAt less cutoff) }
}

/** Removes everything already ticked off the list. Returns how many items that was. */
fun JdbcTransaction.clearChecked(householdId: Long, listId: Long): Int {
    requireList(householdId, listId)
    return ShoppingItems.deleteWhere { (ShoppingItems.listId eq listId) and ShoppingItems.checkedAt.isNotNull() }
}

fun JdbcTransaction.deleteItem(ctx: Ctx, id: Long) {
    val mine = (ShoppingItems.id eq id) and (ShoppingItems.householdId eq ctx.householdId)
    // Locked, so two phones removing it at once record it once.
    ShoppingItems.selectAll().where { mine }.forUpdate().singleOrNull() ?: notFound("Item not found")
    recordEvent(ctx, id, "removed", ItemEventDetails(item = getItem(ctx.householdId, id)))
    ShoppingItems.deleteWhere { mine }
}
