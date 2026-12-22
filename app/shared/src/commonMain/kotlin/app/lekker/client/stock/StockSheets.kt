package app.lekker.client.stock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.offline.AddStock
import app.lekker.client.offline.Change
import app.lekker.client.offline.DeleteStock
import app.lekker.client.offline.EditStock
import app.lekker.client.offline.temporaryId
import app.lekker.client.plan.AddMealSheet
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.today
import app.lekker.client.units.editable
import app.lekker.client.units.parseAmount
import app.lekker.recipes.RecipeSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch

private val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
private val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** A recipe that was just cooked, and the planned meal it was for, if any. */
class Cooked(val recipeId: Long, val name: String, val mealId: Long? = null, val portions: Int = 2, val coverPhotoId: Long? = null)

/** Puts something in the freezer, fridge or cupboard. After cooking, that's the spare portions of [cooked]. */
@Composable
fun AddStockSheet(onClose: () -> Unit, cooked: Cooked? = null) = Sheet(if (cooked != null) "Put ${cooked.name} away" else "Add to stock", onClose) {
    val places = rememberData<List<LocationDto>>("/api/storage", "stock").value.orEmpty()
    val lekker = LocalLekker.current
    val add = rememberAction()
    var isRecipe by remember { mutableStateOf(cooked != null) }
    var recipe by remember { mutableStateOf<RecipeSummary?>(null) }
    val name = rememberTextFieldState()
    val quantity = rememberTextFieldState((cooked?.portions ?: 2).toString())
    var unit by remember { mutableStateOf<String?>(null) }
    var placeId by remember { mutableStateOf<Long?>(null) }
    var addedOn by remember { mutableStateOf(today()) }
    val note = rememberTextFieldState()
    val place = places.find { it.id == placeId } ?: places.find { it.kind == "freezer" } ?: places.firstOrNull()

    if (cooked == null) Segments(listOf(true, false), isRecipe, { if (it) "A recipe" else "Something else" }, { isRecipe = it })
    if (!isRecipe) {
        Field("What is it?", name, placeholder = "e.g. Leftover curry, peas", keyboard = sentences)
    } else if (cooked == null) {
        RecipeField(recipe, { recipe = it })
    }
    val recipeId = cooked?.recipeId ?: recipe?.id
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(if (isRecipe || unit == null) "Portions" else "Amount", quantity, Modifier.weight(1f), keyboard = decimal)
        if (!isRecipe) UnitField(unit, { unit = it }, Modifier.weight(1f), none = "portions")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickerField("Where", place?.name.orEmpty(), places, { it.name }, { placeId = it.id }, Modifier.weight(1f))
        DateField("Added on", addedOn, { addedOn = it }, Modifier.weight(1f), latest = today())
    }
    Field("Note", note, placeholder = "e.g. no cheese on top", keyboard = sentences)
    ErrorText(add.error)
    PrimaryButton(
        "Put it away",
        {
            add.run {
                val input = StockInput(
                    locationId = place!!.id,
                    recipeId = recipeId.takeIf { isRecipe },
                    name = name.string.takeIf { !isRecipe },
                    quantity = parseAmount(quantity.string) ?: 1.0,
                    unit = unit.takeIf { !isRecipe },
                    note = note.string.ifBlank { null },
                    addedAt = addedOn.toString(),
                    mealId = cooked?.mealId,
                )
                val row = StockItemDto(
                    id = temporaryId(),
                    locationId = place.id,
                    locationName = place.name,
                    locationKind = place.kind,
                    name = if (isRecipe) cooked?.name ?: recipe!!.name else name.string.trim(),
                    recipeId = input.recipeId,
                    recipeCoverPhotoId = if (isRecipe) cooked?.coverPhotoId ?: recipe?.coverPhotoId else null,
                    quantity = input.quantity,
                    unit = input.unit,
                    note = input.note,
                    addedAt = addedOn.toString(),
                )
                lekker.outbox.save(AddStock(input, row))
                onClose()
            }
        },
        Modifier.fillMaxWidth(),
        enabled = place != null && if (isRecipe) recipeId != null else name.text.isNotBlank(),
        busy = add.busy,
    )
    if (cooked != null) SecondaryButton("No leftovers", onClose, Modifier.fillMaxWidth())
}

/** Changes something that's put away, or throws it out. */
@Composable
fun EditStockSheet(item: StockItemDto, places: List<LocationDto>, onClose: () -> Unit) = Sheet(item.name, onClose) {
    val lekker = LocalLekker.current
    val save = rememberAction()
    val name = rememberTextFieldState(item.name)
    val quantity = rememberTextFieldState(item.quantity.editable())
    var placeId by remember { mutableStateOf(item.locationId) }
    val firstDay = remember { dayOf(item.addedAt) }
    var addedOn by remember { mutableStateOf(firstDay) }
    val note = rememberTextFieldState(item.note.orEmpty())
    var throwing by remember { mutableStateOf(false) }

    fun send(change: Change) = save.run {
        lekker.outbox.save(change)
        onClose()
    }

    Field("Name", name, keyboard = sentences)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(if (item.unit != null) "Amount" else "Portions", quantity, Modifier.weight(1f), keyboard = decimal)
        PickerField("Where", places.find { it.id == placeId }?.name.orEmpty(), places, { it.name }, { placeId = it.id }, Modifier.weight(1f))
    }
    DateField("Added on", addedOn, { addedOn = it }, latest = today())
    Field("Note", note, keyboard = sentences)
    item.addedBy?.let {
        Text("Put away by $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    var planning by remember { mutableStateOf(false) }
    if (item.unit == null) SecondaryButton("Plan it for a meal", { planning = true }, Modifier.fillMaxWidth())
    if (planning) AddMealSheet(onClose = { planning = false; onClose() }, stockItem = item)
    ErrorText(save.error)
    val amount = parseAmount(quantity.string)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Throw out", { throwing = true }, enabled = !save.busy)
        PrimaryButton(
            "Save",
            {
                // Only what's different, so it doesn't undo a change made on another phone.
                val patch = StockPatch(
                    name = name.string.trim().takeIf { it != item.name },
                    quantity = amount.takeIf { quantity.string != item.quantity.editable() },
                    locationId = placeId.takeIf { it != item.locationId },
                    note = note.string.takeIf { it != item.note.orEmpty() },
                    addedAt = addedOn.toString().takeIf { addedOn != firstDay },
                )
                val place = places.find { it.id == placeId }
                val moved = if (place == null) item else item.copy(locationId = place.id, locationName = place.name, locationKind = place.kind)
                send(EditStock(item, patch, moved))
            },
            Modifier.weight(1f),
            enabled = name.text.isNotBlank() && amount != null,
            busy = save.busy,
        )
    }
    if (throwing) {
        Confirm("Throw out ${item.name}?", "Throw out", { send(DeleteStock(item)) }, { throwing = false })
    }
}
