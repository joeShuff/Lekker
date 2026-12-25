package app.lekker.client.stock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.lekker.client.domain.today
import app.lekker.client.plan.ui.AddMealSheet
import app.lekker.client.plan.ui.NewMeal
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.DateField
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RecipeField
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.UnitField
import app.lekker.stock.StockItemDto
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
private val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** Puts something in the freezer, fridge or cupboard. After cooking, that's the spare portions of [cooked]. */
@Composable
fun AddStockSheet(onClose: () -> Unit, cooked: Cooked? = null) = Sheet(if (cooked != null) "Put ${cooked.name} away" else "Add to stock", onClose) {
    val viewModel = koinViewModel<AddStockViewModel> { parametersOf(cooked) }
    val isRecipe = viewModel.isRecipe
    WhenDone(viewModel.adding, onClose)

    if (cooked == null) Segments(listOf(true, false), isRecipe, { if (it) "A recipe" else "Something else" }, { viewModel.isRecipe = it })
    if (!isRecipe) {
        Field("What is it?", viewModel.name, placeholder = "e.g. Leftover curry, peas", keyboard = sentences)
    } else if (cooked == null) {
        RecipeField(viewModel.recipe, { viewModel.recipe = it })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(if (isRecipe || viewModel.unit == null) "Portions" else "Amount", viewModel.quantity, Modifier.weight(1f), keyboard = decimal)
        if (!isRecipe) UnitField(viewModel.unit, { viewModel.unit = it }, Modifier.weight(1f), none = "portions")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickerField("Where", viewModel.place?.name.orEmpty(), viewModel.places, { it.name }, viewModel::choosePlace, Modifier.weight(1f))
        DateField("Added on", viewModel.addedOn, { viewModel.addedOn = it }, Modifier.weight(1f), latest = today())
    }
    Field("Note", viewModel.note, placeholder = "e.g. no cheese on top", keyboard = sentences)
    ErrorText(viewModel.adding.error)
    PrimaryButton("Put it away", viewModel::add, Modifier.fillMaxWidth(), enabled = viewModel.ready, busy = viewModel.adding.busy)
    if (cooked != null) SecondaryButton("No leftovers", onClose, Modifier.fillMaxWidth())
}

/** Changes something that's put away, or throws it out. */
@Composable
fun EditStockSheet(item: StockItemDto, onClose: () -> Unit) = Sheet(item.name, onClose) {
    val viewModel = koinViewModel<EditStockViewModel> { parametersOf(item) }
    WhenDone(viewModel.saving, onClose)

    Field("Name", viewModel.name, keyboard = sentences)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(if (item.unit != null) "Amount" else "Portions", viewModel.quantity, Modifier.weight(1f), keyboard = decimal)
        PickerField("Where", viewModel.places.find { it.id == viewModel.placeId }?.name.orEmpty(), viewModel.places, { it.name }, { viewModel.placeId = it.id }, Modifier.weight(1f))
    }
    DateField("Added on", viewModel.addedOn, { viewModel.addedOn = it }, latest = today())
    Field("Note", viewModel.note, keyboard = sentences)
    item.addedBy?.let {
        Text("Put away by $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (item.unit == null && LocalHousehold.current.features.plan) SecondaryButton("Plan it for a meal", { viewModel.planning = true }, Modifier.fillMaxWidth())
    if (viewModel.planning) AddMealSheet(onClose, NewMeal(stockItem = item))
    ErrorText(viewModel.saving.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Throw out", { viewModel.throwingOut = true }, enabled = !viewModel.saving.busy)
        PrimaryButton("Save", viewModel::save, Modifier.weight(1f), enabled = viewModel.ready, busy = viewModel.saving.busy)
    }
    if (viewModel.throwingOut) {
        Confirm("Throw out ${item.name}?", "Throw out", viewModel::throwOut, { viewModel.throwingOut = false })
    }
}
