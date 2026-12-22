package app.lekker.client.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.ApiException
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
    val api = LocalLekker.current.api
    val save = rememberAction()
    val name = rememberTextFieldState(item.name)
    val amount = rememberTextFieldState(item.amount?.editable().orEmpty())
    val note = rememberTextFieldState(item.note.orEmpty())
    val tags = rememberTextFieldState(item.tags.joinToString(", "))
    var unit by remember { mutableStateOf(item.unit) }
    var priority by remember { mutableStateOf(item.priority) }
    var aisleId by remember { mutableStateOf(item.categoryId) }
    var listId by remember { mutableStateOf(item.listId) }

    var aisles by remember { mutableStateOf<List<CategoryDto>?>(null) }
    LaunchedEffect(Unit) {
        try {
            aisles = api.get("/api/categories")
        } catch (_: ApiException) {
            // The aisle can't be changed then, but everything else can.
        }
    }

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
                    store.save(
                        item,
                        ShoppingItemPatch(
                            name = name.string,
                            amount = number,
                            clearAmount = number == null,
                            unit = unit,
                            note = note.string,
                            priority = priority,
                            tags = tags.string.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                            categoryId = aisleId,
                            clearCategory = aisleId == null,
                            listId = listId,
                        ),
                    )
                    onClose()
                }
            },
            Modifier.weight(1f),
            enabled = name.text.isNotBlank(),
            busy = save.busy,
        )
    }
}
