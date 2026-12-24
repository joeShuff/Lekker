package app.lekker.client.stock.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.ui.watch
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockItemDto

/** What's in the freezer, fridge and cupboard. */
class StockViewModel(private val stock: StockRepository, saved: SavedStateHandle) : ViewModel() {
    private val fetchedPlaces = watch(stock.places())
    private val fetchedItems = watch(stock.items())

    val places: List<LocationDto> get() = fetchedPlaces.value.orEmpty()
    val loading: Boolean get() = fetchedPlaces.value == null || fetchedItems.value == null
    val error: String? get() = fetchedItems.error ?: fetchedPlaces.error

    private var chosen by saved.saveable { mutableStateOf<Long?>(null) }

    /** The only place to show, or null for all of them. The chosen one may have been deleted since. */
    val place: LocationDto? get() = places.find { it.id == chosen }

    /** What to show, by where it is. */
    val shelves: List<Pair<LocationDto, List<StockItemDto>>>
        get() = places.filter { place == null || it == place }
            .map { p -> p to fetchedItems.value.orEmpty().filter { it.locationId == p.id } }
            .filter { (_, items) -> items.isNotEmpty() }

    fun choosePlace(id: Long?) {
        chosen = id
    }

    var showHistory by saved.saveable { mutableStateOf(false) }
        private set

    fun toggleHistory() {
        showHistory = !showHistory
    }

    /** Whether the sheet for adding something is open. */
    var adding by mutableStateOf(false)

    /** The item whose details are open. */
    var editing by mutableStateOf<StockItemDto?>(null)

    /** Uses one portion, or all of something that isn't in portions. */
    fun use(item: StockItemDto) = stock.use(item, if (item.unit != null) item.quantity else 1.0)
}

/** What has been put in and taken out. */
class StockHistoryViewModel(stock: StockRepository) : ViewModel() {
    private val fetched = watch(stock.history())
    val events: List<StockEventDto>? get() = fetched.value
    val error: String? get() = fetched.error
}
