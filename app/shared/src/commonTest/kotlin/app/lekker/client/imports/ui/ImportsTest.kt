package app.lekker.client.imports.ui

import app.lekker.imports.FieldOption
import app.lekker.imports.ImportField
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportReport
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.ReportItem
import app.lekker.imports.ReportSection
import app.lekker.imports.RunStatus
import app.lekker.imports.ShowWhen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportsTest {
    private val fields = listOf(
        ImportField.Checkbox("meals", "Import meals", default = true),
        ImportField.Radio("slot", "Slot", listOf(FieldOption("dinner", "Dinner"), FieldOption("lunch", "Lunch")), showWhen = ShowWhen("meals", "true")),
        ImportField.Date("from", "From", showWhen = ShowWhen("slot", "lunch")),
        ImportField.Text("orphan", "Orphan", showWhen = ShowWhen("missing", "true")),
    )

    @Test
    fun showsFieldsThatDependOnOthers() {
        fun shown(vararg changes: Pair<String, String>) = fields.shownFor(fields.associate { it.id to it.initial() } + changes).map { it.id }
        assertEquals(listOf("meals", "slot"), shown())
        assertEquals(listOf("meals", "slot", "from"), shown("slot" to "lunch"))
        // A choice nobody can see any more doesn't count.
        assertEquals(listOf("meals"), shown("slot" to "lunch", "meals" to "false"))
    }

    private fun run(vararg items: ReportItem, preview: Boolean = false) = ImportRunDto(
        1, "website", "Website", "link", "From a link", if (preview) RunStatus.PREVIEWED else RunStatus.DONE, preview, "",
        report = ImportReport(listOf(ReportSection(ImportKind.RECIPES, items = items.toList()))),
    )

    @Test
    fun opensTheOnlyRecipe() {
        val pie = ReportItem("Pie", Outcome.CREATE, lekkerId = 7, applied = true)
        assertEquals(7, run(pie).onlyRecipe())
        assertNull(run(pie, pie).onlyRecipe())
        assertNull(run(pie, preview = true).onlyRecipe())
        assertNull(run(pie.copy(outcome = Outcome.FAIL)).onlyRecipe())
    }

    @Test
    fun knowsWhatIsLeftToImport() {
        fun work(outcome: Outcome, applied: Boolean) = ReportSection(ImportKind.MEALS, items = listOf(ReportItem("Pie", outcome, applied = applied))).hasWork()
        assertTrue(work(Outcome.CREATE, applied = false))
        assertFalse(work(Outcome.CREATE, applied = true))
        assertFalse(work(Outcome.SKIP, applied = false))
    }

    @Test
    fun choosesOnlyForWhatWouldBeImported() {
        fun choosable(kind: ImportKind, outcome: Outcome, applied: Boolean = false, source: String? = "9") =
            ReportItem("Pie", outcome, applied = applied, sourceRecipe = source).choosable(kind)
        assertTrue(choosable(ImportKind.RECIPES, Outcome.CREATE))
        assertTrue(choosable(ImportKind.RECIPES, Outcome.OMIT)) // To change your mind.
        assertFalse(choosable(ImportKind.RECIPES, Outcome.SKIP))
        assertFalse(choosable(ImportKind.RECIPES, Outcome.CREATE, applied = true))
        assertTrue(choosable(ImportKind.MEALS, Outcome.CREATE))
        assertFalse(choosable(ImportKind.MEALS, Outcome.LINK))
        assertFalse(choosable(ImportKind.MEALS, Outcome.CREATE, source = null))
    }
}
