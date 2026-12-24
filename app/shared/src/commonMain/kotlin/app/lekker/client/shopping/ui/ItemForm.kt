package app.lekker.client.shopping.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.ui.components.string
import app.lekker.client.units.domain.Units
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemPatch

/** The details of [item] as they're being changed. */
class ItemForm(val item: ShoppingItemDto) {
    val name = TextFieldState(item.name)
    val amount = TextFieldState(item.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty())
    val note = TextFieldState(item.note.orEmpty())
    val tags = TextFieldState(item.tags.joinToString(", "))
    var unit by mutableStateOf(Units[item.unit])
    var priority by mutableStateOf(item.priority)
    var aisleId by mutableStateOf(item.categoryId)
    var listId by mutableStateOf(item.listId)

    fun patch(): ShoppingItemPatch {
        val number = amount.string.trim().replace(',', '.').toDoubleOrNull()
        return ShoppingItemPatch(
            name = name.string,
            amount = number,
            clearAmount = number == null,
            unit = unit?.code,
            note = note.string,
            priority = priority,
            tags = tags.string.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            categoryId = aisleId,
            clearCategory = aisleId == null,
            listId = listId,
        )
    }
}
