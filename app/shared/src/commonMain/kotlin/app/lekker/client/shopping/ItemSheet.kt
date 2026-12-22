package app.lekker.client.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.data.rememberData
import app.lekker.client.offline.EditItem
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.UnitField
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.units.editable
import app.lekker.client.units.parseAmount
import app.lekker.ingredients.CategoryDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemPatch

/** An item's details, to look at or change. */
@Composable
fun ItemSheet(store: ShoppingStore, item: ShoppingItemDto, onClose: () -> Unit) {
    Sheet(item.name, onClose) { ItemForm(store, item, onClose) }
}

@Composable
private fun ItemForm(store: ShoppingStore, item: ShoppingItemDto, onClose: () -> Unit) {
    val save = rememberAction()
    val name = rememberTextFieldState(item.name)
    val amount = rememberTextFieldState(item.amount?.editable().orEmpty())
    val note = rememberTextFieldState(item.note.orEmpty())
    val tags = rememberTextFieldState(item.tags.joinToString(", "))
    var unit by remember { mutableStateOf(item.unit) }
    var priority by remember { mutableStateOf(item.priority) }
    var aisleId by remember { mutableStateOf(item.categoryId) }
    var listId by remember { mutableStateOf(item.listId) }

    // Without them the aisle can't be changed, but everything else can.
    val aisles = rememberData<List<CategoryDto>>("/api/categories", "categories").value

    Field("Item", name, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Amount", amount, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        UnitField(unit, { unit = it }, Modifier.weight(1f))
    }
    Field(
        "Details",
        note,
        hint = "Brand, size, variety… e.g. “the 4 pint one” or “ripe”",
        keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    Segments(listOf("optional", "normal", "urgent"), priority, ::priorityName, { priority = it })
    Field("Tags", tags, hint = "Comma separated, e.g. aldi, party")
    aisles?.let { all ->
        PickerField(
            "Aisle",
            all.find { it.id == aisleId }?.name ?: "Other",
            listOf(null) + all,
            name = { it?.name ?: "Other" },
            onSelect = { aisleId = it?.id },
        )
    }
    val lists = store.lists.orEmpty()
    if (lists.size > 1) {
        PickerField("List", lists.find { it.id == listId }?.name.orEmpty(), lists, name = { it.name }, onSelect = { listId = it.id })
    }
    item.addedBy?.let { who ->
        Text(
            "Added by $who" + item.recipeName?.let { " for $it" }.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ErrorText(save.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Remove", {
            store.remove(item)
            onClose()
        })
        PrimaryButton(
            "Save",
            {
                save.run {
                    val number = parseAmount(amount.string)
                    // Only what's different, so it doesn't undo a change made on another phone.
                    val patch = ShoppingItemPatch(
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
                    store.save(EditItem(item, patch, aisles?.find { it.id == aisleId }?.name))
                    onClose()
                }
            },
            Modifier.weight(1f),
            enabled = name.text.isNotBlank(),
            busy = save.busy,
        )
    }
}
