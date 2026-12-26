package app.lekker.client.recipes.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.ui.components.moved
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.client.units.domain.parseAmount
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.ParsedLineDto
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeSummary
import kotlinx.serialization.json.Json

private val rowsSaver = Saver<RecipeRows, String>({ Json.encodeToString(it) }, { Json.decodeFromString(it) })

/** A recipe that's being written: a new one, or [recipe] with changes. It's all kept if the phone puts the app away. */
class RecipeEditor(recipe: RecipeDetail?, saved: SavedStateHandle) {
    val name = saved.textField("name", recipe?.name.orEmpty())
    val description = saved.textField("description", recipe?.description.orEmpty())
    val servings = saved.textField("servings", (recipe?.servings ?: 4).toString())
    val prep = saved.textField("prep", recipe?.prepMinutes?.toString().orEmpty())
    val cook = saved.textField("cook", recipe?.cookMinutes?.toString().orEmpty())
    val tags = saved.textField("tags", recipe?.tags.orEmpty().joinToString(", "))
    val notes = saved.textField("notes", recipe?.notes.orEmpty())
    val source = saved.textField("source", recipe?.sourceUrl.orEmpty())

    var rows by saved.saveable(stateSaver = rowsSaver) { mutableStateOf(recipe?.toRows() ?: RecipeRows()) }
        private set

    /** The key of the row that's open. */
    private var openKey by saved.saveable { mutableStateOf<Int?>(null) }
    val openIngredient: IngredientRow? get() = rows.ingredients.find { it.key == openKey }
    val openStep: StepRow? get() = rows.steps.find { it.key == openKey }

    /** What it looked like to begin with. */
    private val before by saved.saveable { mutableStateOf(asText()) }

    /** Whether there's anything to lose. */
    val changed: Boolean get() = asText() != before

    private fun asText() = Json.encodeToString(toInput(rows))

    /** What to save, without any rows that were never filled in. */
    fun toInput(): RecipeInput = toInput(rows.tidied())

    private fun toInput(rows: RecipeRows) = RecipeInput(
        name = name.string.trim(),
        description = description.string.ifBlank { null },
        servings = servings.string.trim().toIntOrNull()?.coerceAtLeast(1) ?: 4,
        prepMinutes = prep.string.trim().toIntOrNull(),
        cookMinutes = cook.string.trim().toIntOrNull(),
        sourceUrl = source.string.trim().ifEmpty { null },
        notes = notes.string.ifBlank { null },
        tags = tags.string.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        photoIds = rows.photoIds,
        ingredients = rows.ingredients.map { it.toInput() },
        steps = rows.steps.map { it.toInput() },
    )

    // Photos

    fun addPhoto(id: Long) {
        rows = rows.copy(photoIds = rows.photoIds + id)
    }

    fun removePhoto(id: Long) {
        rows = rows.copy(photoIds = rows.photoIds - id)
    }

    fun makeCover(id: Long) {
        rows = rows.copy(photoIds = listOf(id) + (rows.photoIds - id))
    }

    // Rows

    fun open(key: Int) {
        openKey = key
    }

    fun closeRow() {
        rows = rows.tidied()
        openKey = null
    }

    /** Adds an empty one and opens it. */
    fun addIngredient() {
        val tidy = rows.tidied()
        val row = IngredientRow(tidy.nextKey(), section = tidy.ingredients.lastOrNull()?.section.orEmpty())
        rows = tidy.copy(ingredients = tidy.ingredients + row)
        openKey = row.key
    }

    fun addStep() {
        val tidy = rows.tidied()
        val row = StepRow(tidy.nextKey())
        rows = tidy.copy(steps = tidy.steps + row)
        openKey = row.key
    }

    fun addPasted(lines: List<ParsedLineDto>) {
        rows = rows.plus(lines)
    }

    fun moveIngredient(from: Int, to: Int) {
        rows = rows.copy(ingredients = rows.ingredients.moved(from, to))
    }

    fun moveStep(from: Int, to: Int) {
        rows = rows.copy(steps = rows.steps.moved(from, to))
    }

    fun removeIngredient(key: Int) {
        rows = rows.copy(ingredients = rows.ingredients.filter { it.key != key })
        closeRow()
    }

    fun removeStep(key: Int) {
        rows = rows.copy(steps = rows.steps.filter { it.key != key })
        closeRow()
    }

    /** Changes the row with this key, if it's still there. */
    fun changeIngredient(key: Int, edit: (IngredientRow) -> IngredientRow) {
        rows.ingredients.find { it.key == key }?.let { rows = rows.with(edit(it)) }
    }

    fun changeStep(key: Int, edit: (StepRow) -> StepRow) {
        rows.steps.find { it.key == key }?.let { rows = rows.with(edit(it)) }
    }

    /** Keeps what's typed in an ingredient's boxes. Something from the [library] gets its usual unit. */
    fun typeIngredient(key: Int, name: String, amount: String, note: String, section: String, library: List<IngredientDto>) = changeIngredient(key) { row ->
        val known = if (name == row.name) null else library.find { it.name.equals(name.trim(), ignoreCase = true) }
        row.copy(name = name, amount = parseAmount(amount), unit = row.unit ?: known?.defaultUnit, note = note, section = section)
    }

    /** Links the open ingredient to the recipe it can be made from, taking all that makes. */
    fun makeFrom(recipe: RecipeSummary) = openIngredient?.let { open ->
        changeIngredient(open.key) {
            it.copy(name = it.name.ifBlank { recipe.name }, madeFrom = MadeFrom(recipe.id, recipe.name, recipe.servings.toDouble()))
        }
    }

    /** Keeps how much of the linked recipe an ingredient takes, once that's a number. */
    fun typeMadeFrom(key: Int, servings: String) = changeIngredient(key) { row ->
        val number = parseAmount(servings)?.takeIf { it > 0 }
        if (number == null) row else row.copy(madeFrom = row.madeFrom?.copy(servings = number))
    }

    fun typeStep(key: Int, text: String, minutes: String) = changeStep(key) { it.copy(text = text, minutes = minutes.trim().toIntOrNull()) }

    /** The sections other than this row's, to pick from. */
    fun otherSections(row: IngredientRow): List<String> = rows.ingredients.map { it.section }.filter { it.isNotBlank() && it != row.section }.distinct()

    /** What steps can link to. */
    val ingredientNames: List<String> get() = rows.ingredients.map { it.name.trim() }.distinct()
}
