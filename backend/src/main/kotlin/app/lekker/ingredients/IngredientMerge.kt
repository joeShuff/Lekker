package app.lekker.ingredients

import app.lekker.core.badRequest
import app.lekker.recipes.RecipeIngredients
import app.lekker.recipes.RecipeSteps
import app.lekker.recipes.StepLinks
import app.lekker.shopping.Purchases
import app.lekker.shopping.ShoppingItemEvents
import app.lekker.shopping.ShoppingItems
import app.lekker.stock.StockItems
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Folds one ingredient into another, e.g. "onions" into "Onion", everywhere it's used. Returns the one kept. */
fun JdbcTransaction.mergeIngredient(householdId: Long, id: Long, intoId: Long): IngredientDto {
    if (intoId == id) badRequest("Pick a different ingredient to merge into")
    val from = getIngredient(householdId, id)
    val into = getIngredient(householdId, intoId)
    // Step links point at the ingredient too: re-point them in the recipes that use it.
    val recipeIds = RecipeIngredients.select(RecipeIngredients.recipeId).where { RecipeIngredients.ingredientId eq id }
        .map { it[RecipeIngredients.recipeId] }.distinct()
    if (recipeIds.isNotEmpty()) {
        RecipeSteps.selectAll().where { (RecipeSteps.recipeId inList recipeIds) and (RecipeSteps.text like "%{{ingredient:$id%") }
            .forEach { row ->
                val text = StepLinks.retarget(row[RecipeSteps.text], id, into.id)
                RecipeSteps.update({ RecipeSteps.id eq row[RecipeSteps.id] }) { it[RecipeSteps.text] = text }
            }
    }
    RecipeIngredients.update({ RecipeIngredients.ingredientId eq id }) { it[ingredientId] = into.id }
    ShoppingItems.update({ (ShoppingItems.ingredientId eq id) and (ShoppingItems.householdId eq householdId) }) { it[ingredientId] = into.id }
    Purchases.update({ (Purchases.ingredientId eq id) and (Purchases.householdId eq householdId) }) { it[ingredientId] = into.id }
    ShoppingItemEvents.update({ (ShoppingItemEvents.ingredientId eq id) and (ShoppingItemEvents.householdId eq householdId) }) { it[ingredientId] = into.id }
    StockItems.update({ (StockItems.ingredientId eq id) and (StockItems.householdId eq householdId) }) { it[ingredientId] = into.id }
    if (into.categoryId == null && from.categoryId != null) {
        Ingredients.update({ Ingredients.id eq into.id }) { it[categoryId] = from.categoryId }
    }
    if (from.bulkStored && !into.bulkStored) {
        Ingredients.update({ Ingredients.id eq into.id }) { it[bulkStored] = true }
    }
    Ingredients.deleteWhere { (Ingredients.id eq id) and (Ingredients.householdId eq householdId) }
    return getIngredient(householdId, into.id)
}
