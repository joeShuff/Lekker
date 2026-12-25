package app.lekker.client.imports.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.imports.domain.ImportRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.watch
import app.lekker.imports.ChoiceKind
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.RecipeChoiceRequest
import app.lekker.imports.ReportItem
import app.lekker.imports.ReportSection
import app.lekker.imports.RunStatus
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Whether importing this would still add or change something. */
fun ReportSection.hasWork() = items.any { !it.applied && (it.outcome == Outcome.CREATE || it.outcome == Outcome.UPDATE) }

/** Whether you can still say what happens to this item's recipe. A meal that's already in Lekker keeps its recipe, whatever is chosen. */
fun ReportItem.choosable(kind: ImportKind) = !applied && sourceRecipe != null && when (kind) {
    ImportKind.RECIPES -> outcome != Outcome.SKIP && outcome != Outcome.FAIL
    ImportKind.MEALS -> outcome == Outcome.CREATE
    ImportKind.ITEMS, ImportKind.PURCHASES -> false
}

/** The recipe to open straight away, when a single one was brought in from a link. */
fun ImportRunDto.onlyRecipe(): Long? {
    if (status != RunStatus.DONE || preview) return null
    val section = report?.sections?.singleOrNull()?.takeIf { it.kind == ImportKind.RECIPES }
    return section?.items?.singleOrNull()?.takeIf { it.outcome != Outcome.FAIL }?.lekkerId
}

class ImportRunViewModel(private val id: Long, private val repository: ImportRepository) : ViewModel() {
    private val fetched = watch(repository.run(id))

    /** Null while it loads. */
    val run: ImportRunDto? get() = fetched.value
    val error: String? get() = fetched.error
    val running: Boolean get() = run?.status == RunStatus.RUNNING
    val sections: List<ReportSection> get() = run?.report?.sections.orEmpty()

    init {
        // Live updates say how it's getting on too. This is for when they've dropped.
        viewModelScope.launch {
            while (true) {
                delay(2.seconds)
                if (running) fetched.refresh()
            }
        }
    }

    // After a preview: which of what it found to bring in

    val toImport: List<ImportKind> get() = sections.filter { it.hasWork() }.map { it.kind }
    val applying = action()

    fun import(kinds: List<ImportKind>) = applying.run { repository.apply(id, kinds) }

    // What to do with one of its recipes, and the meals that use it

    val saving = action()

    /** The recipe, or a meal that uses it, that we're choosing for. */
    var choosing by mutableStateOf<ReportItem?>(null)
        private set

    /** Whether they're picking the recipe in Lekker that it is. */
    var picking by mutableStateOf(false)
        private set
    private val choosingFor: Map<ImportKind, List<ReportItem>>
        get() = sections.associate { section -> section.kind to section.items.filter { it.sourceRecipe == choosing?.sourceRecipe } }
    val choosingName: String get() = choosingFor[ImportKind.RECIPES]?.firstOrNull()?.name ?: choosing?.name.orEmpty()

    /** How many meals it changes too. */
    val choosingMeals: Int get() = choosingFor[ImportKind.MEALS].orEmpty().count { !it.applied }
    val canUndoChoice: Boolean get() = choosingFor.values.flatten().any { it.chosen }

    fun startChoosing(item: ReportItem) {
        choosing = item
        picking = false
    }

    fun stopChoosing() {
        choosing = null
    }

    fun pickRecipe() {
        picking = true
    }

    /** Leaves it out, points it at the recipe in Lekker with this id, or goes back to what the import would have done. */
    fun choose(kind: ChoiceKind, recipeId: Long? = null) {
        choosing?.let { save(it, kind, recipeId) }
        choosing = null
    }

    fun useSuggestion(item: ReportItem) = save(item, ChoiceKind.LINK, item.suggestion?.id)

    private fun save(item: ReportItem, kind: ChoiceKind, recipeId: Long?) {
        val source = item.sourceRecipe ?: return
        saving.run { repository.choose(id, RecipeChoiceRequest(source, kind, recipeId)) }
    }
}
