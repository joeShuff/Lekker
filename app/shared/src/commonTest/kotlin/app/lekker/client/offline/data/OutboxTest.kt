package app.lekker.client.offline.data

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.FakeServer
import app.lekker.client.ViewModelTest
import app.lekker.client.data.Cache
import app.lekker.client.data.LekkerApi
import app.lekker.client.domain.isTemporary
import app.lekker.client.shopping.ui.ShoppingViewModel
import app.lekker.client.shoppingItem
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class OutboxTest : ViewModelTest() {
    private val milk = shoppingItem(1, "Milk")
    private val eggs = shoppingItem(2, "Eggs")

    /** What the phone keeps when the app is closed. */
    private val settings = MapSettings()
    private val files = SavedFiles()

    /** Opens the app, on a phone that may have had it open before. */
    private suspend fun open(online: Boolean = true): Pair<FakeServer, ShoppingViewModel> {
        val server = FakeServer(settings, files)
        server.items = listOf(milk, eggs)
        if (server.session.owner == null) {
            server.session.connect("lekker.test")
            server.session.signIn("joe@example.com", "password123")
        }
        server.online = online
        val koin = server.app.koin
        val viewModel = ShoppingViewModel(koin.get(), koin.get(), koin.get(), SavedStateHandle())
        until { viewModel.detail != null }
        return server to viewModel
    }

    private val FakeServer.outbox get() = app.koin.get<Outbox>()
    private val FakeServer.waiting get() = outbox.waiting(session.owner).map { it.change.label }
    private val FakeServer.failed get() = outbox.failed(session.owner).map { it.label }
    private val FakeServer.writes get() = requests.filter { "/shopping-" in it && !it.startsWith("GET") }
    private val ShoppingViewModel.names get() = detail?.items.orEmpty().map { it.name }

    private fun ShoppingViewModel.type(text: String) {
        newItem.text.setTextAndPlaceCursorAtEnd(text)
        newItem.submit()
    }

    @Test
    fun opensWithTheLastListWhenOffline() = running {
        open()
        val (server, viewModel) = open(online = false)
        assertEquals(listOf("Milk", "Eggs"), viewModel.names)
        assertFalse(server.app.koin.get<LekkerApi>().reachable)
        assertEquals(null, viewModel.error)
    }

    @Test
    fun keepsChangesThroughARestartAndSendsThemInOrder() = running {
        val (first, before) = open()
        first.online = false
        before.toggle(eggs)
        before.type("Bread")
        val bread = before.detail!!.items.last()
        assertTrue(isTemporary(bread.id))
        before.toggle(bread)
        assertEquals(listOf("Milk"), before.names)

        val (server, viewModel) = open(online = false)
        assertEquals(listOf("Milk"), viewModel.names)
        assertEquals(listOf("Tick off Eggs", "Add Bread", "Tick off Bread"), server.waiting)

        server.online = true
        server.outbox.flush()
        // Bread was ticked by the id the server gave it.
        assertEquals(
            listOf("POST /api/shopping-items/2/check", "POST /api/shopping-lists/1/items/bulk", "POST /api/shopping-items/3/check"),
            server.writes,
        )
        assertEquals(emptyList(), server.waiting)
        assertEquals(listOf("Milk"), viewModel.names)
        assertEquals(3, server.outbox.realId(bread.id))
        until { server.requests.last().startsWith("GET") }
        assertEquals(listOf("Milk"), viewModel.names)
    }

    @Test
    fun sendsTheSameIdEachTime() = running {
        val (server, viewModel) = open()
        server.online = false
        viewModel.toggle(eggs)
        server.outbox.flush()
        server.outbox.flush()
        server.online = true
        server.outbox.flush()
        assertEquals(1, server.changeIds.distinct().size)
        assertTrue(server.changeIds.size > 1)
    }

    @Test
    fun aScreenHearsWhenItsChangeIsTurnedDown() = running {
        val (server, viewModel) = open()
        server.refusing = true
        viewModel.edit(eggs)
        val form = viewModel.editing!!
        form.name.setTextAndPlaceCursorAtEnd("Duck eggs")
        viewModel.save(form)
        until { viewModel.saving.error != null }
        assertEquals("Not today", viewModel.saving.error)
        assertEquals(listOf("Milk", "Eggs"), viewModel.names)
        assertEquals(emptyList(), server.failed)
    }

    @Test
    fun aChangeTurnedDownLaterIsReportedAndTakesWhatNeedsItAlong() = running {
        val (server, viewModel) = open()
        server.online = false
        viewModel.type("Bread")
        viewModel.toggle(viewModel.detail!!.items.last())
        server.online = true
        server.refusing = true
        server.outbox.flush()
        assertEquals(listOf("Add Bread"), server.failed)
        assertEquals(listOf("Milk", "Eggs"), viewModel.names)
        server.outbox.dismissFailed(server.session.owner)
        assertEquals(emptyList(), server.failed)
    }

    @Test
    fun quietlyDropsAChangeToSomethingSomeoneElseDeleted() = running {
        val (server, viewModel) = open()
        server.items = listOf(milk)
        viewModel.toggle(eggs)
        until { server.waiting.isEmpty() }
        assertEquals(emptyList(), server.failed)
    }

    @Test
    fun signingOutForgetsListsButKeepsChanges() = running {
        val (server, viewModel) = open()
        server.online = false
        viewModel.toggle(eggs)
        val owner = server.session.owner
        server.session.signOut()
        server.app.koin.get<Cache>().clear()
        pass(1.seconds)
        assertEquals(listOf("outbox.json"), files.names())
        assertEquals(1, server.outbox.waiting(owner).size)
        assertEquals(emptyList(), server.waiting)
    }
}
