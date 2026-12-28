package app.lekker.shopping

import app.lekker.core.MAX_NAME
import app.lekker.core.MAX_TEXT
import app.lekker.core.checkAmount
import app.lekker.core.checkLength
import app.lekker.core.iso
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.ingredients.findIngredientByName
import app.lekker.ingredients.nameForms
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.OffsetDateTime

/**
 * Unticking within this long means the tick was a mistake, so the purchase is taken back.
 * Later than that, it means the item is needed again, and the earlier purchase still happened.
 */
const val UNDO_PURCHASE_HOURS = 12L

/** Records that a [ShoppingItems] row was bought, and counts it towards its suggestion. */
fun JdbcTransaction.recordPurchase(item: ResultRow, userId: Long, shopId: Long?, at: OffsetDateTime) {
    val householdId = item[ShoppingItems.householdId]
    Purchases.insert {
        it[Purchases.householdId] = householdId
        it[itemId] = item[ShoppingItems.id].value
        it[name] = item[ShoppingItems.name]
        it[ingredientId] = item[ShoppingItems.ingredientId]
        it[amount] = item[ShoppingItems.amount]
        it[unit] = item[ShoppingItems.unit]
        it[note] = item[ShoppingItems.note]
        it[Purchases.shopId] = shopId
        it[boughtBy] = userId
        it[boughtAt] = at
    }
    remember(householdId, item[ShoppingItems.name], used = true)
}

/** Records something bought before Lekker knew about it, by [boughtBy] if they're a member, and counts it towards its suggestion. */
fun JdbcTransaction.recordPastPurchase(householdId: Long, name: String, amount: Double?, unit: String?, note: String?, boughtBy: Long?, at: OffsetDateTime): Long {
    checkLength(name, MAX_NAME, "The name")
    checkLength(note, MAX_TEXT, "The note")
    checkAmount(amount)
    remember(householdId, name, used = true, at = at)
    return Purchases.insertAndGetId {
        it[Purchases.householdId] = householdId
        it[Purchases.name] = name
        it[ingredientId] = findIngredientByName(householdId, name)
        it[Purchases.amount] = amount
        it[Purchases.unit] = unit
        it[Purchases.note] = note
        it[Purchases.boughtBy] = boughtBy
        it[boughtAt] = at
    }.value
}

/** Takes back the purchase made by ticking this item, if that was recent enough to be a mistake. */
fun JdbcTransaction.undoPurchase(householdId: Long, itemId: Long) {
    val mistakes = Purchases.selectAll().where {
        (Purchases.householdId eq householdId) and (Purchases.itemId eq itemId) and
            (Purchases.boughtAt greater now().minusHours(UNDO_PURCHASE_HOURS))
    }.toList()
    mistakes.forEach { row ->
        Purchases.deleteWhere { Purchases.id eq row[Purchases.id] }
        forgetUse(householdId, row[Purchases.name], row[Purchases.boughtAt])
    }
}

/** What was bought since [since], newest first; only things whose name contains [query] when given. */
fun JdbcTransaction.listPurchases(householdId: Long, since: OffsetDateTime, query: String?): List<PurchaseDto> {
    val forms = nameForms(query ?: "")
    return Purchases
        .join(Shops, JoinType.LEFT, Purchases.shopId, Shops.id)
        .join(Users, JoinType.LEFT, Purchases.boughtBy, Users.id)
        .selectAll().where { (Purchases.householdId eq householdId) and (Purchases.boughtAt greater since) }
        .orderBy(Purchases.boughtAt to SortOrder.DESC, Purchases.id to SortOrder.DESC)
        .filter { row -> forms.isEmpty() || forms.any { it in row[Purchases.name].lowercase() } }
        .map {
            PurchaseDto(
                name = it[Purchases.name],
                ingredientId = it[Purchases.ingredientId],
                amount = it[Purchases.amount],
                unit = it[Purchases.unit],
                note = it[Purchases.note],
                shopName = it.getOrNull(Shops.name),
                boughtBy = it.getOrNull(Users.displayName),
                boughtAt = it[Purchases.boughtAt].iso(),
            )
        }
}
