package app.lekker.core

import app.lekker.ingredients.seedCategories
import app.lekker.shopping.seedShopping
import app.lekker.stock.seedStorage
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction

/** What every new household starts with. */
fun JdbcTransaction.seedHousehold(householdId: Long) {
    seedCategories(householdId)
    seedShopping(householdId)
    seedStorage(householdId)
}
