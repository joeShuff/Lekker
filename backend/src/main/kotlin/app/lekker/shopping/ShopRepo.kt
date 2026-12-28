package app.lekker.shopping

import app.lekker.core.badRequest
import app.lekker.core.checkName
import app.lekker.core.now
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

fun JdbcTransaction.requireShop(householdId: Long, shopId: Long?) {
    if (shopId == null) return
    if (!Shops.selectAll().where { (Shops.id eq shopId) and (Shops.householdId eq householdId) }.any()) badRequest("Unknown shop")
}

fun JdbcTransaction.listShops(householdId: Long): List<ShopDto> =
    Shops.selectAll().where { Shops.householdId eq householdId }.orderBy(Shops.name to SortOrder.ASC)
        .map { ShopDto(it[Shops.id].value, it[Shops.name], shopOrder(it[Shops.id].value).trips) }

fun JdbcTransaction.shopOrder(shopId: Long): ShopOrder {
    val checkoffs = ShopCheckoffs.selectAll().where { ShopCheckoffs.shopId eq shopId }
        .orderBy(ShopCheckoffs.checkedAt to SortOrder.DESC).limit(2000)
        .map { Checkoff(it[ShopCheckoffs.itemKey], it[ShopCheckoffs.categoryId], it[ShopCheckoffs.checkedAt].toInstant()) }
    return ShopOrderLearner.learn(checkoffs, now().toInstant())
}

fun JdbcTransaction.createShop(householdId: Long, input: ShopInput) {
    checkName(input.name, "Give the shop a name")
    Shops.insert {
        it[Shops.householdId] = householdId
        it[name] = input.name.trim()
        it[createdAt] = now()
    }
}

fun JdbcTransaction.renameShop(householdId: Long, id: Long, input: ShopInput) {
    checkName(input.name, "Give the shop a name")
    Shops.update({ (Shops.id eq id) and (Shops.householdId eq householdId) }) { it[name] = input.name.trim() }
}

fun JdbcTransaction.deleteShop(householdId: Long, id: Long) {
    Shops.deleteWhere { (Shops.id eq id) and (Shops.householdId eq householdId) }
}

/** Throws away the walking order learned for a shop, e.g. after it's been refitted. */
fun JdbcTransaction.forgetShopOrder(householdId: Long, shopId: Long) {
    ShopCheckoffs.deleteWhere { (ShopCheckoffs.shopId eq shopId) and (ShopCheckoffs.householdId eq householdId) }
}
