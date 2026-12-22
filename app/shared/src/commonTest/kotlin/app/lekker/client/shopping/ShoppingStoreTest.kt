package app.lekker.client.shopping

import app.lekker.client.FakeServer
import app.lekker.client.data.Cache
import app.lekker.client.offline.isTemporary
import app.lekker.client.shoppingItem
import app.lekker.shopping.ShoppingItemInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

class ShoppingStoreTest {
    private val milk = shoppingItem(1, "Milk")
    private val eggs = shoppingItem(2, "Eggs")
    private val rice = shoppingItem(3, "Rice")

    private fun shopping(test: suspend TestScope.(FakeServer, ShoppingStore) -> Unit) = runTest {
        val server = FakeServer(scope = this)
        server.items = listOf(milk, eggs, rice)
        server.lekker.session.connect("lekker.test")
        server.lekker.session.signIn("joe@example.com", "password123")
        val store = ShoppingStore(server.lekker, Cache(server.lekker))
        store.refresh()
        test(server, store)
    }

    /** Waits for changes to reach the server, which answers in real time rather than the test's. */
    private suspend fun until(condition: () -> Boolean) {
        repeat(500) {
            if (condition()) return
            withContext(Dispatchers.Default) { delay(10) }
        }
        error("Still waiting")
    }

    private val ShoppingStore.names get() = shown.map { it.name }

    @Test
    fun aTickedItemKeepsItsPlaceUntilTheListSettles() = shopping { server, store ->
        store.toggle(eggs)
        assertTrue(store.isTicked(eggs))
        until { server.bought == listOf(eggs) }
        store.refresh()
        assertEquals(listOf("Milk", "Eggs", "Rice"), store.names)
        assertEquals(emptyList(), store.recent)

        store.settle()
        assertEquals(listOf("Milk", "Rice"), store.names)
        assertEquals(listOf(eggs), store.recent)
    }

    @Test
    fun tappingAgainPutsItBack() = shopping { server, store ->
        store.toggle(eggs)
        store.toggle(eggs)
        assertFalse(store.isTicked(eggs))
        until { server.requests.any { it.endsWith("/2/uncheck") } }
        store.refresh()
        assertFalse(store.isTicked(eggs))
        assertEquals(listOf("Milk", "Eggs", "Rice"), store.names)
    }

    @Test
    fun aChangeTheServerRefusesIsTakenBack() = shopping { server, store ->
        server.refusing = true
        store.toggle(eggs)
        assertTrue(store.isTicked(eggs))
        until { server.lekker.outbox.failed(server.lekker.session.owner).isNotEmpty() }
        assertEquals(listOf("Tick off Eggs: Not today"), server.lekker.outbox.failed(server.lekker.session.owner).map { "${it.label}: ${it.reason}" })
        assertFalse(store.isTicked(eggs))
    }

    @Test
    fun aRemovalCanBeUndoneUntilItsSent() = shopping { server, store ->
        store.remove(eggs)
        assertEquals(listOf("Milk", "Rice"), store.names)
        store.undoRemove()
        assertEquals(listOf("Milk", "Eggs", "Rice"), store.names)

        store.remove(rice)
        store.deleteRemoved()
        assertEquals(listOf("Milk", "Eggs"), store.names)
        until { server.items == listOf(milk, eggs) }
        assertEquals(listOf("DELETE /api/shopping-items/3"), server.requests.filter { it.startsWith("DELETE") })
    }

    @Test
    fun anAddedItemShowsAtOnceAndOnlyOnce() = shopping { server, store ->
        store.add(ShoppingItemInput(text = "Bread"))
        assertEquals(listOf("Milk", "Eggs", "Rice", "Bread"), store.names)
        until { !isTemporary(store.shown.last().id) }
        assertEquals(listOf("Milk", "Eggs", "Rice", "Bread"), store.names)
        assertEquals(4, server.items.size)

        // Already there, so the server adds to it instead of making a second one.
        store.add(ShoppingItemInput(text = "2 egg"))
        assertEquals(4, store.shown.size)
    }

    @Test
    fun checkIfNeededMovesOrRemovesAndUndoes() = shopping { server, store ->
        val stored = rice.copy(checkIfNeeded = true)
        server.items = listOf(milk, stored)
        store.refresh()

        store.answer(stored, needed = true)
        assertFalse(store.shown.last().checkIfNeeded)
        store.undoAnswer(stored, needed = true)
        assertTrue(store.shown.last().checkIfNeeded)

        store.answer(stored, needed = false)
        assertEquals(listOf("Milk"), store.names)
        until { server.items == listOf(milk) }
    }

    @Test
    fun keepsTheShopChosenOnThisPhone() = shopping { server, store ->
        store.chooseShop(1)
        assertEquals("Lidl", store.shop?.name)
        assertEquals("Lidl", ShoppingStore(server.lekker, Cache(server.lekker)).also { it.refresh() }.shop?.name)
        store.chooseShop(null)
        assertEquals(null, store.shop)
    }
}
