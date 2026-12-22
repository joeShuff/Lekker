package app.lekker.client.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.units.Units
import app.lekker.client.units.commonUnits
import app.lekker.client.units.label
import app.lekker.ingredients.CategoryDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemPatch

/** An item's details, to look at or change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemSheet(store: ShoppingStore, item: ShoppingItemDto, onClose: () -> Unit) {
    ModalBottomSheet(
        onClose,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        ItemForm(store, item, onClose)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemForm(store: ShoppingStore, item: ShoppingItemDto, onClose: () -> Unit) {
    val api = LocalLekker.current.api
    val save = rememberAction()
    val name = rememberTextFieldState(item.name)
    val amount = rememberTextFieldState(item.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty())
    val note = rememberTextFieldState(item.note.orEmpty())
    val tags = rememberTextFieldState(item.tags.joinToString(", "))
    var unit by remember { mutableStateOf(Units[item.unit]) }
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

    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(item.name, style = MaterialTheme.typography.titleLarge)
        Field("Item", name, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Amount", amount, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            PickerField(
                "Unit",
                unit?.label ?: "–",
                listOf(null) + commonUnits + (Units.all - commonUnits.toSet()),
                name = { it?.label ?: "–" },
                onSelect = { unit = it },
                Modifier.weight(1f),
            )
        }
        Field(
            "Details",
            note,
            hint = "Brand, size, variety… e.g. “the 4 pint one” or “ripe”",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val priorities = listOf("optional", "normal", "urgent")
            priorities.forEachIndexed { index, p ->
                SegmentedButton(priority == p, { priority = p }, SegmentedButtonDefaults.itemShape(index, priorities.size)) {
                    Text(priorityName(p))
                }
            }
        }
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
                        val number = amount.string.trim().replace(',', '.').toDoubleOrNull()
                        store.save(
                            item,
                            ShoppingItemPatch(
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
}
