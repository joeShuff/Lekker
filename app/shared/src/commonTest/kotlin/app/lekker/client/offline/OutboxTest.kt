package app.lekker.client.offline

import app.lekker.client.FakeServer
import app.lekker.client.data.ApiException
import app.lekker.client.data.Cache
import app.lekker.client.shopping.ShoppingStore
import app.lekker.client.shoppingItem
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutboxTest {
    private val milk = shoppingItem(1, "Milk")
    private val eggs = shoppingItem(2, "Eggs")

    /** What the phone keeps when the app is closed. */
    private val settings = MapSettings()
    private val files = SavedFiles()

    /** Opens the app, on a phone that may have had it open before. */
    private suspend fun TestScope.open(online: Boolean = true): Pair<FakeServer, ShoppingStore> {
        val server = FakeServer(settings, this, files)
        server.items = listOf(milk, eggs)
        if (server.lekker.session.owner == null) {
            server.lekker.session.connect("lekker.test")
            server.lekker.session.signIn("joe@example.com", "password123")
        }
        server.online = online
        val store = ShoppingStore(server.lekker, Cache(server.lekker))
        store.refresh()
        return server to store
    }

    private val FakeServer.outbox get() = lekker.outbox
    private val FakeServer.waiting get() = outbox.waiting(lekker.session.owner).map { it.change.label }
    private val FakeServer.failed get() = outbox.failed(lekker.session.owner).map { it.label }
    private val FakeServer.writes get() = requests.filter { "/shopping-" in it && !it.startsWith("GET") }
    private val ShoppingStore.names get() = detail?.items.orEmpty().map { it.name }

    /** Waits for the server, which answers in real time rather than the test's. */
    private suspend fun until(condition: () -> Boolean) {
        repeat(500) {
            if (condition()) return
            withContext(Dispatchers.Default) { delay(10) }
        }
        error("Still waiting")
    }

    @Test
    fun opensWithTheLastListWhenOffline() = runTest {
        open()
        val (server, store) = open(online = false)
        assertEquals(listOf("Milk", "Eggs"), store.names)
        assertFalse(server.lekker.api.reachable)
        assertEquals(null, store.error)
    }

    @Test
    fun keepsChangesThroughARestartAndSendsThemInOrder() = runTest {
        val (first, before) = open()
        first.online = false
        before.toggle(eggs)
        before.add(ShoppingItemInput(text = "Bread"))
        val bread = before.detail!!.items.last()
        assertTrue(isTemporary(bread.id))
        before.toggle(bread)
        assertEquals(listOf("Milk"), before.names)

        val (server, store) = open(online = false)
        assertEquals(listOf("Milk"), store.names)
        assertEquals(listOf("Tick off Eggs", "Add Bread", "Tick off Bread"), server.waiting)

        server.online = true
        server.outbox.flush()
        // Bread was ticked by the id the server gave it.
        assertEquals(
            listOf("POST /api/shopping-items/2/check", "POST /api/shopping-lists/1/items/bulk", "POST /api/shopping-items/3/check"),
            server.writes,
        )
        assertEquals(emptyList(), server.waiting)
        assertEquals(listOf("Milk"), store.names)
        assertEquals(3, server.outbox.realId(bread.id))
        store.refresh()
        assertEquals(listOf("Milk"), store.names)
    }

    @Test
    fun sendsTheSameIdEachTime() = runTest {
        val (server, store) = open()
        server.online = false
        store.toggle(eggs)
        server.outbox.flush()
        server.outbox.flush()
        server.online = true
        server.outbox.flush()
        assertEquals(1, server.changeIds.distinct().size)
        assertTrue(server.changeIds.size > 1)
    }

    @Test
    fun aScreenHearsWhenItsChangeIsTurnedDown() = runTest {
        val (server, store) = open()
        server.refusing = true
        // With real time to answer in, as the test's own clock would run out first.
        val error = withContext(Dispatchers.Default) {
            assertFailsWith<ApiException> { store.save(EditItem(eggs, ShoppingItemPatch(name = "Duck eggs"))) }
        }
        assertEquals("Not today", error.message)
        assertEquals(listOf("Milk", "Eggs"), store.names)
        assertEquals(emptyList(), server.failed)
    }

    @Test
    fun aChangeTurnedDownLaterIsReportedAndTakesWhatNeedsItAlong() = runTest {
        val (server, store) = open()
        server.online = false
        store.add(ShoppingItemInput(text = "Bread"))
        store.toggle(store.detail!!.items.last())
        server.online = true
        server.refusing = true
        server.outbox.flush()
        assertEquals(listOf("Add Bread"), server.failed)
        assertEquals(listOf("Milk", "Eggs"), store.names)
        server.outbox.dismissFailed(server.lekker.session.owner)
        assertEquals(emptyList(), server.failed)
    }

    @Test
    fun quietlyDropsAChangeToSomethingSomeoneElseDeleted() = runTest {
        val (server, store) = open()
        server.items = listOf(milk)
        store.toggle(eggs)
        until { server.waiting.isEmpty() }
        assertEquals(emptyList(), server.failed)
    }

    @Test
    fun signingOutForgetsListsButKeepsChanges() = runTest {
        val (server, store) = open()
        server.online = false
        store.toggle(eggs)
        val owner = server.lekker.session.owner
        server.lekker.session.signOut()
        server.lekker.signedOut()
        assertEquals(listOf("outbox.json"), files.names())
        assertEquals(1, server.outbox.waiting(owner).size)
        assertEquals(emptyList(), server.waiting)
    }
}
