package app.lekker.client.stock.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.client.stock.domain.StockRepository
import app.lekker.stock.LocationDto
import app.lekker.stock.StockInput
import app.lekker.stock.StockItemDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StockViewModelTest : ViewModelTest() {
    private val stock get() = server.app.koin.get<StockRepository>()

    @Test
    fun usesAPortionStraightAway() = stocked {
        val viewModel = StockViewModel(stock, SavedStateHandle())
        assertTrue(viewModel.loading)
        until { !viewModel.loading }
        assertEquals(listOf("Fridge" to listOf(2.0)), viewModel.shelves.map { (place, items) -> place.name to items.map { it.quantity } })

        viewModel.use(viewModel.shelves.single().second.single())
        assertEquals(1.0, viewModel.shelves.single().second.single().quantity)

        viewModel.choosePlace(2)
        assertEquals(emptyList(), viewModel.shelves)
    }

    @Test
    fun putsThingsInTheFreezerUnlessToldOtherwise() = stocked {
        server.answer("POST /api/stock", curry)
        val viewModel = AddStockViewModel(cooked = null, stock)
        until { viewModel.place != null }
        assertEquals("Freezer", viewModel.place?.name)
        assertFalse(viewModel.ready)

        viewModel.name.setTextAndPlaceCursorAtEnd("Peas")
        viewModel.unit = "g"
        viewModel.quantity.setTextAndPlaceCursorAtEnd("500")
        assertTrue(viewModel.ready)
        viewModel.add()
        until { viewModel.adding.done }
        val sent = lekkerJson.decodeFromString<StockInput>(server.bodies.getValue("POST /api/stock"))
        assertEquals(StockInput(locationId = 2, name = "Peas", quantity = 500.0, unit = "g", addedAt = sent.addedAt), sent)
    }

    private val curry = StockItemDto(
        id = 1, locationId = 1, locationName = "Fridge", locationKind = "fridge", name = "Curry", quantity = 2.0, addedAt = "2026-12-22T09:00:00Z",
    )

    private fun stocked(test: suspend () -> Unit) = signedIn {
        server.answer("GET /api/storage", listOf(LocationDto(1, "Fridge", "fridge"), LocationDto(2, "Freezer", "freezer")))
        server.answer("GET /api/stock", listOf(curry))
        test()
    }
}
