package app.lekker.client.shopping.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.ViewModelTest
import app.lekker.client.domain.isTemporary
import app.lekker.client.offline.data.Outbox
import app.lekker.client.shoppingItem
import app.lekker.shopping.ShoppingItemDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ShoppingViewModelTest : ViewModelTest() {
    private val milk = shoppingItem(1, "Milk")
    private val eggs = shoppingItem(2, "Eggs")
    private val rice = shoppingItem(3, "Rice")

    private suspend fun opened(): ShoppingViewModel {
        val koin = server.app.koin
        val viewModel = ShoppingViewModel(koin.get(), koin.get(), koin.get(), SavedStateHandle())
        until { viewModel.detail != null }
        return viewModel
    }

    private fun shopping(test: suspend (ShoppingViewModel) -> Unit) = signedIn {
        server.items = listOf(milk, eggs, rice)
        test(opened())
    }

    /** Waits for a change to reach the server, and for the list to be fetched after it. */
    private suspend fun fetchedAgain(changed: () -> Boolean) {
        until(changed)
        until { server.requests.lastIndexOf("GET /api/shopping-lists/1") > server.requests.indexOfLast { it.startsWith("POST") } }
    }

    private fun ShoppingViewModel.type(text: String) {
        newItem.text.setTextAndPlaceCursorAtEnd(text)
        newItem.submit()
    }

    private val ShoppingViewModel.names get() = shown.map { it.name }

    @Test
    fun aTickedItemKeepsItsPlaceUntilTheListSettles() = shopping { viewModel ->
        viewModel.toggle(eggs)
        assertTrue(viewModel.isTicked(eggs))
        fetchedAgain { server.bought == listOf(eggs) }
        assertEquals(listOf("Milk", "Eggs", "Rice"), viewModel.names)
        assertEquals(emptyList(), viewModel.recent)

        pass(9.seconds)
        viewModel.touched()
        pass(9.seconds)
        assertEquals(listOf("Milk", "Eggs", "Rice"), viewModel.names)
        pass(2.seconds)
        assertEquals(listOf("Milk", "Rice"), viewModel.names)
        assertEquals(listOf(eggs), viewModel.recent)
    }

    @Test
    fun tappingAgainPutsItBack() = shopping { viewModel ->
        viewModel.toggle(eggs)
        viewModel.toggle(eggs)
        assertFalse(viewModel.isTicked(eggs))
        fetchedAgain { server.requests.any { it.endsWith("/2/uncheck") } }
        assertFalse(viewModel.isTicked(eggs))
        assertEquals(listOf("Milk", "Eggs", "Rice"), viewModel.names)
    }

    @Test
    fun aChangeTheServerRefusesIsTakenBack() = shopping { viewModel ->
        server.refusing = true
        viewModel.toggle(eggs)
        assertTrue(viewModel.isTicked(eggs))
        val outbox = server.app.koin.get<Outbox>()
        until { outbox.failed(server.session.owner).isNotEmpty() }
        assertEquals(listOf("Tick off Eggs: Not today"), outbox.failed(server.session.owner).map { "${it.label}: ${it.reason}" })
        assertFalse(viewModel.isTicked(eggs))
    }

    @Test
    fun aRemovalCanBeUndoneUntilItsSent() = shopping { viewModel ->
        viewModel.remove(eggs)
        assertEquals(listOf("Milk", "Rice"), viewModel.names)
        viewModel.undoRemove()
        assertEquals(listOf("Milk", "Eggs", "Rice"), viewModel.names)

        viewModel.remove(rice)
        pass(5.seconds)
        assertEquals(listOf(rice), viewModel.removed)
        pass(2.seconds)
        assertEquals(emptyList(), viewModel.removed)
        assertEquals(listOf("Milk", "Eggs"), viewModel.names)
        until { server.items == listOf(milk, eggs) }
        assertEquals(listOf("DELETE /api/shopping-items/3"), server.requests.filter { it.startsWith("DELETE") })
    }

    @Test
    fun anAddedItemShowsAtOnceAndOnlyOnce() = shopping { viewModel ->
        viewModel.type("Bread")
        assertEquals(listOf("Milk", "Eggs", "Rice", "Bread"), viewModel.names)
        until { !isTemporary(viewModel.shown.last().id) }
        assertEquals(listOf("Milk", "Eggs", "Rice", "Bread"), viewModel.names)
        assertEquals(4, server.items.size)

        // Already there, so the server adds to it instead of making a second one.
        viewModel.type("2 egg")
        assertEquals(4, viewModel.shown.size)
    }

    @Test
    fun checkIfNeededMovesOrRemovesAndUndoes() = signedIn {
        val stored = rice.copy(checkIfNeeded = true)
        server.items = listOf(milk, stored)
        val viewModel = opened()

        viewModel.answer(stored, needed = true)
        assertFalse(viewModel.shown.last().checkIfNeeded)
        assertEquals(Answer(stored, needed = true), viewModel.lastAnswer)
        viewModel.undoAnswer()
        assertTrue(viewModel.shown.last().checkIfNeeded)

        viewModel.answer(stored, needed = false)
        assertEquals(listOf("Milk"), viewModel.names)
        pass(9.seconds)
        assertEquals(null, viewModel.lastAnswer)
        until { server.items == listOf(milk) }
    }

    @Test
    fun keepsTheShopChosenOnThisPhone() = shopping { viewModel ->
        viewModel.chooseShop(1)
        assertEquals("Lidl", viewModel.shop?.name)
        assertEquals("Lidl", opened().shop?.name)
        viewModel.chooseShop(null)
        assertEquals(null, viewModel.shop)
    }

    @Test
    fun filtersByTagAndForgetsATagThatHasGone() = signedIn {
        server.items = listOf(milk.copy(tags = listOf("party")), eggs)
        val viewModel = opened()
        viewModel.toggleTag("party")
        assertEquals(mapOf<String?, List<String>>("Other" to listOf("Milk")), viewModel.toBuy.mapValues { (_, items) -> items.map { it.name } })

        viewModel.remove(viewModel.shown.first())
        viewModel.deleteRemoved()
        assertEquals(null, viewModel.tag)
        assertEquals(mapOf<String?, List<ShoppingItemDto>>("Other" to listOf(eggs)), viewModel.toBuy)
    }

    @Test
    fun savesAnItemsDetailsOrSaysWhyNot() = shopping { viewModel ->
        viewModel.edit(eggs)
        val form = viewModel.editing!!
        form.name.setTextAndPlaceCursorAtEnd("Duck eggs")
        server.refusing = true
        viewModel.save(form)
        until { viewModel.saving.error != null }
        assertEquals(form, viewModel.editing)

        server.refusing = false
        viewModel.save(form)
        until { viewModel.editing == null }
        assertEquals(listOf("Milk", "Duck eggs", "Rice"), viewModel.names)
    }
}
