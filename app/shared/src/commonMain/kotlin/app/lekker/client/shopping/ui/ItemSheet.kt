package app.lekker.client.shopping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.UnitField

/** An item's details, to look at or change. */
@Composable
fun ItemSheet(viewModel: ShoppingViewModel, form: ItemForm) = Sheet(form.item.name, viewModel::stopEditing) {
    val item = form.item
    Field("Item", form.name, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Amount", form.amount, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        UnitField(form.unit, { form.unit = it }, Modifier.weight(1f))
    }
    Field(
        "Details",
        form.note,
        hint = "Brand, size, variety… e.g. “the 4 pint one” or “ripe”",
        keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    Segments(listOf("optional", "normal", "urgent"), form.priority, ::priorityName, { form.priority = it })
    Field("Tags", form.tags, hint = "Comma separated, e.g. aldi, party")
    viewModel.aisles?.let { all ->
        PickerField(
            "Aisle",
            all.find { it.id == form.aisleId }?.name ?: "Other",
            listOf(null) + all,
            name = { it?.name ?: "Other" },
            onSelect = { form.aisleId = it?.id },
        )
    }
    val lists = viewModel.lists.orEmpty()
    if (lists.size > 1) {
        PickerField("List", lists.find { it.id == form.listId }?.name.orEmpty(), lists, name = { it.name }, onSelect = { form.listId = it.id })
    }
    item.addedBy?.let { who ->
        Text(
            "Added by $who" + item.recipeName?.let { " for $it" }.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ErrorText(viewModel.saving.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Remove", {
            viewModel.remove(item)
            viewModel.stopEditing()
        })
        PrimaryButton(
            "Save",
            { viewModel.save(form) },
            Modifier.weight(1f),
            enabled = form.name.text.isNotBlank(),
            busy = viewModel.saving.busy,
        )
    }
}
