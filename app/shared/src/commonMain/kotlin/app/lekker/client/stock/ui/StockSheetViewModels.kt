package app.lekker.client.stock.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.dayOf
import app.lekker.client.domain.today
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.client.units.domain.editable
import app.lekker.client.units.domain.parseAmount
import app.lekker.recipes.RecipeSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import app.lekker.stock.StockPatch

/** A recipe that was just cooked, and the planned meal it was for, if any. */
class Cooked(val recipeId: Long, val name: String, val mealId: Long? = null, val portions: Int = 2, val coverPhotoId: Long? = null)

/** Something to put away: after cooking, the spare portions of [cooked]. */
class AddStockViewModel(private val cooked: Cooked?, private val stock: StockRepository) : ViewModel() {
    private val fetchedPlaces = watch(stock.places())
    val places: List<LocationDto> get() = fetchedPlaces.value.orEmpty()

    var isRecipe by mutableStateOf(cooked != null)
    var recipe by mutableStateOf<RecipeSummary?>(null)
    private val recipeId: Long? get() = cooked?.recipeId ?: recipe?.id
    val name = TextFieldState()
    val quantity = TextFieldState((cooked?.portions ?: 2).toString())
    var unit by mutableStateOf<String?>(null)
    private var placeId by mutableStateOf<Long?>(null)
    var addedOn by mutableStateOf(today())
    val note = TextFieldState()

    /** Where to put it: the freezer, unless another place was picked. */
    val place: LocationDto? get() = places.find { it.id == placeId } ?: places.find { it.kind == "freezer" } ?: places.firstOrNull()

    fun choosePlace(place: LocationDto) {
        placeId = place.id
    }

    val adding = action()
    val ready: Boolean get() = place != null && if (isRecipe) recipeId != null else name.text.isNotBlank()

    fun add() = adding.run {
        val place = place ?: return@run
        val input = StockInput(
            locationId = place.id,
            recipeId = recipeId.takeIf { isRecipe },
            name = name.string.takeIf { !isRecipe },
            quantity = parseAmount(quantity.string) ?: 1.0,
            unit = unit.takeIf { !isRecipe },
            note = note.string.ifBlank { null },
            addedAt = addedOn.toString(),
            mealId = cooked?.mealId,
        )
        if (isRecipe) {
            stock.add(input, place, cooked?.name ?: recipe?.name.orEmpty(), cooked?.coverPhotoId ?: recipe?.coverPhotoId)
        } else {
            stock.add(input, place, name.string.trim(), recipeCoverPhotoId = null)
        }
    }
}

class EditStockViewModel(private val item: StockItemDto, private val stock: StockRepository) : ViewModel() {
    private val fetchedPlaces = watch(stock.places())
    val places: List<LocationDto> get() = fetchedPlaces.value.orEmpty()

    val name = TextFieldState(item.name)
    val quantity = TextFieldState(item.quantity.editable())
    var placeId by mutableStateOf(item.locationId)
    private val firstDay = dayOf(item.addedAt)
    var addedOn by mutableStateOf(firstDay)
    val note = TextFieldState(item.note.orEmpty())

    /** Whether we're picking a meal to have it for. */
    var planning by mutableStateOf(false)

    /** Whether we're asking if they're sure. */
    var throwingOut by mutableStateOf(false)

    val saving = action()
    val ready: Boolean get() = name.text.isNotBlank() && parseAmount(quantity.string) != null

    fun save() = saving.run {
        // Only what's different, so it doesn't undo a change made on another phone.
        val patch = StockPatch(
            name = name.string.trim().takeIf { it != item.name },
            quantity = parseAmount(quantity.string).takeIf { quantity.string != item.quantity.editable() },
            locationId = placeId.takeIf { it != item.locationId },
            note = note.string.takeIf { it != item.note.orEmpty() },
            addedAt = addedOn.toString().takeIf { addedOn != firstDay },
        )
        stock.edit(item, patch, places.find { it.id == placeId })
    }

    fun throwOut() = saving.run { stock.throwOut(item) }
}
