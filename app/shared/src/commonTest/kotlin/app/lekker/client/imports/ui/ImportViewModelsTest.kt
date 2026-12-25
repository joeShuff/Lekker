package app.lekker.client.imports.ui

import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.imports.ChoiceKind
import app.lekker.imports.FieldOption
import app.lekker.imports.ImportActionDto
import app.lekker.imports.ImportField
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportReport
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.RecipeChoiceRequest
import app.lekker.imports.ReportItem
import app.lekker.imports.ReportSection
import app.lekker.imports.RunStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportViewModelsTest : ViewModelTest() {
    private val address = ImportField.Text("url", "Address")
    private val preview = ImportField.Checkbox("preview", "Preview first", default = true)
    private val slot = ImportField.Dropdown("slot", "Slot", listOf(FieldOption("dinner", "Dinner")), default = "dinner")
    private val run = ImportRunDto(
        4, "tandoor", "Tandoor", "server", "From a server", RunStatus.PREVIEWED, true, "2026-12-24T09:00:00Z",
        report = ImportReport(
            listOf(
                ReportSection(ImportKind.RECIPES, items = listOf(ReportItem("Pie", Outcome.CREATE, sourceRecipe = "9"))),
                ReportSection(ImportKind.MEALS, items = listOf(ReportItem("Pie night", Outcome.CREATE, sourceRecipe = "9"))),
            ),
        ),
    )

    @Test
    fun connectsBeforeAskingForTheRest() = signedIn {
        val action = ImportActionDto("server", "From a server", "", listOf(address, preview), connect = true)
        server.answer("GET /api/import/providers", listOf(ImportProviderDto("tandoor", "Tandoor", "", "link", listOf(action))))
        server.answer("POST /api/import/tandoor/server/connect", listOf<ImportField>(slot))
        server.answer("POST /api/import/tandoor/server", run)
        val viewModel = ImportFormViewModel("tandoor", "server", "", server.app.koin.get())
        until { viewModel.form != null }
        assertEquals(listOf<ImportField>(address), viewModel.shown)
        viewModel.change(address, "tandoor.test")
        viewModel.send()
        until { viewModel.connected && !viewModel.sending.busy }
        assertEquals(listOf(address, slot, preview), viewModel.shown)
        assertTrue(viewModel.previewing)

        // Somewhere else may ask for something else.
        viewModel.change(address, "other.test")
        assertTrue(viewModel.connecting)
        viewModel.send()
        until { viewModel.connected && !viewModel.sending.busy }
        viewModel.send()
        until { viewModel.startedRun == 4L }
    }

    @Test
    fun choosesForARecipeAndItsMeals() = signedIn {
        server.answer("GET /api/import/runs/4", run)
        server.answer("PUT /api/import/runs/4/choices", run)
        val viewModel = ImportRunViewModel(4, server.app.koin.get())
        until { viewModel.run != null }
        assertEquals(listOf(ImportKind.RECIPES, ImportKind.MEALS), viewModel.toImport)
        // Through the meal, as that's the same recipe.
        viewModel.startChoosing(viewModel.sections[1].items[0])
        assertEquals("Pie" to 1, viewModel.choosingName to viewModel.choosingMeals)
        assertFalse(viewModel.canUndoChoice)
        viewModel.choose(ChoiceKind.OMIT)
        assertNull(viewModel.choosing)
        until { viewModel.saving.done }
        val sent = lekkerJson.decodeFromString<RecipeChoiceRequest>(server.bodies.getValue("PUT /api/import/runs/4/choices"))
        assertEquals(RecipeChoiceRequest("9", ChoiceKind.OMIT), sent)
    }
}
