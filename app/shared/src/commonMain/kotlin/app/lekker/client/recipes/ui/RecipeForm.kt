package app.lekker.client.recipes.ui

import app.lekker.ingredients.ParsedLineDto
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.MadeFromInput
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeStepInput
import kotlinx.serialization.Serializable

/** The photos, ingredients and steps of a recipe that's being written. The rest of it is plain text boxes. */
@Serializable
data class RecipeRows(
    val photoIds: List<Long> = emptyList(),
    val ingredients: List<IngredientRow> = emptyList(),
    val steps: List<StepRow> = emptyList(),
) {
    fun nextKey() = maxOf(ingredients.maxOfOrNull { it.key } ?: 0, steps.maxOfOrNull { it.key } ?: 0) + 1

    fun with(row: IngredientRow) = copy(ingredients = ingredients.map { if (it.key == row.key) row else it })

    fun with(row: StepRow) = copy(steps = steps.map { if (it.key == row.key) row else it })

    /** Without the rows that were added but never filled in. */
    fun tidied() = copy(
        ingredients = ingredients.filter { it.name.isNotBlank() },
        steps = steps.filter { it.text.isNotBlank() || it.photoId != null },
    )

    /** Adds a pasted list to the end. */
    fun plus(lines: List<ParsedLineDto>): RecipeRows {
        val first = nextKey()
        return copy(
            ingredients = ingredients + lines.mapIndexed { i, line ->
                IngredientRow(first + i, line.name, line.amount, line.unit, line.note.orEmpty())
            },
        )
    }
}

@Serializable
data class IngredientRow(
    val key: Int,
    val name: String = "",
    val amount: Double? = null,
    val unit: String? = null,
    val note: String = "",
    val section: String = "",
    val optional: Boolean = false,
    /** The recipe it can be made from. */
    val madeFrom: MadeFrom? = null,
) {
    fun toInput() = RecipeIngredientInput(
        name = name.trim(),
        amount = amount,
        unit = unit,
        note = note.ifBlank { null },
        section = section.ifBlank { null },
        optional = optional,
        madeFrom = madeFrom?.let { MadeFromInput(it.recipeId, it.servings) },
    )
}

/** Its [text] has ingredient links written as names, see [toWritten]. */
@Serializable
data class StepRow(val key: Int, val text: String = "", val minutes: Int? = null, val photoId: Long? = null) {
    fun toInput() = RecipeStepInput(text, minutes, photoId)
}

fun RecipeDetail.toRows(): RecipeRows {
    val names = ingredients.associate { it.ingredientId to it.name }
    val lines = ingredients.mapIndexed { i, line ->
        IngredientRow(i + 1, line.name, line.amount, line.unit, line.note.orEmpty(), line.section.orEmpty(), line.optional, line.madeFrom)
    }
    return RecipeRows(
        photoIds,
        lines,
        steps.mapIndexed { i, step -> StepRow(lines.size + i + 1, toWritten(step.text, names), step.minutes, step.photoId) },
    )
}

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }

/**
 * A step's text with its links as {{Butter}} or {{Butter|100 g}}, for editing. The server matches the names when it's
 * saved. A link to an ingredient no longer in the recipe keeps its id.
 */
fun toWritten(text: String, names: Map<Long, String>): String = storedLink.replace(text) { m ->
    val (id, amount, unit) = m.destructured
    val name = names[id.toLong()]
    when {
        name == null -> m.value
        amount.isEmpty() -> "{{$name}}"
        else -> "{{$name|${"$amount $unit".trim()}}}"
    }
}

private val writtenLink = Regex("""\{\{([^{}|]+)(?:\|([^{}]*))?\}\}""")

/** Written text without the brackets: "Add 100 g Butter". */
fun readable(written: String): String = writtenLink.replace(written) { "${it.groupValues[2]} ${it.groupValues[1]}".trim() }

/** What to put at the cursor for a link to [name], with spaces either side where they're needed. */
fun linkBetween(before: CharSequence, name: String, after: CharSequence): String {
    val start = if (before.isEmpty() || before.last().isWhitespace()) "" else " "
    val end = if (after.isEmpty() || after.first().isWhitespace() || after.first() in ".,;:!?)") "" else " "
    return "$start{{$name}}$end"
}
