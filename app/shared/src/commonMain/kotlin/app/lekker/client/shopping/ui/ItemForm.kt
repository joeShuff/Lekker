package app.lekker.client.shopping.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.ui.components.string
import app.lekker.client.units.domain.editable
import app.lekker.client.units.domain.parseAmount
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemPatch

/** The details of [item] as they're being changed. */
class ItemForm(val item: ShoppingItemDto) {
    val name = TextFieldState(item.name)
    val amount = TextFieldState(item.amount?.editable().orEmpty())
    val note = TextFieldState(item.note.orEmpty())
    val tags = TextFieldState(item.tags.joinToString(", "))
    var unit by mutableStateOf(item.unit)
    var priority by mutableStateOf(item.priority)
    var aisleId by mutableStateOf(item.categoryId)
    var listId by mutableStateOf(item.listId)

    /** Only what's different, so it doesn't undo a change made on another phone. */
    fun patch(): ShoppingItemPatch {
        val number = parseAmount(amount.string)
        return ShoppingItemPatch(
            name = name.string.trim().takeIf { it != item.name },
            amount = number.takeIf { amount.string != item.amount?.editable().orEmpty() },
            clearAmount = number == null && item.amount != null,
            unit = unit.takeIf { it != item.unit },
            note = note.string.takeIf { it != item.note.orEmpty() },
            priority = priority.takeIf { it != item.priority },
            tags = tags.string.split(",").map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it != item.tags },
            categoryId = aisleId.takeIf { it != item.categoryId },
            clearCategory = aisleId == null && item.categoryId != null,
            listId = listId.takeIf { it != item.listId },
        )
    }
}
