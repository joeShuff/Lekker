package app.lekker.client.shopping.domain

import app.lekker.client.domain.temporaryId
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import kotlin.time.Clock

/** How an item will probably look on the list, until the server says. */
internal fun ShoppingItemInput.toItem(listId: Long, name: String) = ShoppingItemDto(
    id = temporaryId(),
    listId = listId,
    name = name,
    ingredientId = ingredientId,
    amount = amount,
    unit = unit,
    note = note,
    priority = priority ?: "normal",
    tags = tags.orEmpty(),
    categoryId = categoryId,
    recipeId = recipeId,
    createdAt = Clock.System.now().toString(),
)
