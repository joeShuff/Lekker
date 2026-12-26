package app.lekker.client.shopping.domain

import app.lekker.plan.PlannedIngredient
import app.lekker.recipes.MadeFrom
import app.lekker.shopping.ShoppingItemInput

/** An ingredient that could go on a list. */
class ListLine(
    val key: String,
    val label: String,
    val detail: String? = null,
    /** Why it starts unticked, like having some already. */
    val skipReason: String? = null,
    /** The recipe it can be made from instead. */
    val madeFrom: MadeFrom? = null,
    /** It's being made, so it isn't bought: what the recipe needs is in the list instead. */
    val making: Boolean = false,
    val input: ShoppingItemInput,
)

/** [checkStock] is off when nobody can see what's in stock, so there's no saying to skip it for that. */
fun PlannedIngredient.toLine(detail: String?, checkStock: Boolean = true) = ListLine(
    key = "$ingredientId-${unit.orEmpty()}-${madeFrom?.recipeId ?: ""}",
    label = name,
    detail = detail,
    skipReason = if (inStock && checkStock) "You have some in stock" else if (optional) "Optional" else null,
    madeFrom = madeFrom,
    making = making,
    input = ShoppingItemInput(
        ingredientId = ingredientId,
        amount = amount,
        unit = unit,
        recipeId = recipeIds.firstOrNull(),
        mealIds = mealIds.ifEmpty { null },
    ),
)
