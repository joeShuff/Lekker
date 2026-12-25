package app.lekker.client.shopping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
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
import app.lekker.client.units.domain.Units
import app.lekker.client.units.domain.commonUnits
import app.lekker.client.units.domain.label

/** An item's details, to look at or change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemSheet(viewModel: ShoppingViewModel, form: ItemForm) {
    ModalBottomSheet(
        viewModel::stopEditing,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        ItemFields(viewModel, form)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemFields(viewModel: ShoppingViewModel, form: ItemForm) {
    val item = form.item
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(item.name, style = MaterialTheme.typography.titleLarge)
        Field("Item", form.name, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Amount", form.amount, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            PickerField(
                "Unit",
                form.unit?.label ?: "–",
                listOf(null) + commonUnits + (Units.all - commonUnits.toSet()),
                name = { it?.label ?: "–" },
                onSelect = { form.unit = it },
                Modifier.weight(1f),
            )
        }
        Field(
            "Details",
            form.note,
            hint = "Brand, size, variety… e.g. “the 4 pint one” or “ripe”",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val priorities = listOf("optional", "normal", "urgent")
            priorities.forEachIndexed { index, p ->
                SegmentedButton(form.priority == p, { form.priority = p }, SegmentedButtonDefaults.itemShape(index, priorities.size)) {
                    Text(priorityName(p))
                }
            }
        }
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
}
