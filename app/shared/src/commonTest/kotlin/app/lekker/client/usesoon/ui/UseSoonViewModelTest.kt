package app.lekker.client.usesoon.ui

import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.usesoon.KeepInput
import app.lekker.usesoon.UseSoonItem
import app.lekker.usesoon.UseSoonList
import app.lekker.usesoon.UseSoonMeal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class UseSoonViewModelTest : ViewModelTest() {
    private fun item(id: Long, name: String) = UseSoonItem("shopping", id, name, since = "2026-12-19", keepDays = 5, keepName = name, bestBy = "2026-12-24")

    private val leeks = item(1, "Leeks")
    private val milk = item(2, "Milk")
    private val ham = item(3, "Ham").copy(meal = UseSoonMeal(9, "Pie", "2026-12-24"), covered = true)

    private fun soon(test: suspend (UseSoonViewModel) -> Unit) = signedIn {
        server.answer("GET /api/use-soon", UseSoonList(listOf(leeks, milk, ham), emptyList()))
        val viewModel = UseSoonViewModel(server.app.koin.get(), server.session)
        until { viewModel.toEat.isNotEmpty() }
        test(viewModel)
    }

    @Test
    fun usingSomethingUpCanBeUndoneForAWhile() = soon { viewModel ->
        val request = "POST /api/use-soon/shopping/1/used"
        server.answers[request] = "{}"
        assertEquals(listOf("Pie"), viewModel.covered.keys.map { it.title })
        viewModel.use(leeks)
        assertEquals(listOf(milk), viewModel.toEat)
        viewModel.undo()
        assertEquals(listOf(leeks, milk), viewModel.toEat)

        viewModel.use(leeks)
        pass(5.seconds)
        assertEquals(emptySet(), server.bodies.keys)
        server.answer("GET /api/use-soon", UseSoonList(listOf(milk, ham), emptyList()))
        pass(2.seconds)
        assertEquals(listOf(milk), viewModel.toEat)
        until { request in server.bodies }
    }

    @Test
    fun remembersHowLongSomethingKeeps() = soon { viewModel ->
        server.answers["PUT /api/use-soon/keep-times"] = "{}"
        viewModel.chosen = milk
        viewModel.changeKeepDays(7)
        assertEquals(7, viewModel.chosen?.keepDays)
        until { server.bodies.isNotEmpty() }
        assertEquals(KeepInput("Milk", days = 7), lekkerJson.decodeFromString(server.bodies.values.single()))
        viewModel.hide(milk)
        assertEquals(listOf(leeks), viewModel.toEat)
        assertEquals(listOf("Milk"), viewModel.hidden)
    }
}
