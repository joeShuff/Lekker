package app.lekker.client.recipes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.ui.components.Action
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PhotoStrip
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.components.UnitField
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.units.editable
import app.lekker.client.units.parseAmount
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.ParseRequest
import app.lekker.ingredients.ParsedLineDto

/** One ingredient of a recipe. Changes are kept as they're typed, so closing it any way at all loses nothing. */
@Composable
fun IngredientSheet(
    row: IngredientRow,
    sections: List<String>,
    onChange: (IngredientRow) -> Unit,
    onRemove: () -> Unit,
    onAnother: () -> Unit,
    onClose: () -> Unit,
) = Sheet("Ingredient", onClose) {
    // Adding another reuses the sheet, starting afresh.
    key(row.key) {
        val library = rememberData<List<IngredientDto>>("/api/ingredients", "ingredients").value.orEmpty()
        val name = rememberTextFieldState(row.name)
        val amount = rememberTextFieldState(row.amount?.editable().orEmpty())
        val note = rememberTextFieldState(row.note)
        val section = rememberTextFieldState(row.section)
        val latest by rememberUpdatedState(row)
        KeepChanges(name, amount, note, section) {
            // Fills in the usual unit when it's something from the library.
            val known = if (name.string == latest.name) null else library.find { it.name.equals(name.string.trim(), ignoreCase = true) }
            onChange(
                latest.copy(
                    name = name.string,
                    amount = parseAmount(amount.string),
                    unit = latest.unit ?: known?.defaultUnit,
                    note = note.string,
                    section = section.string,
                ),
            )
        }

        Field("Ingredient", name, Modifier.focusRequester(rememberFirstFocus(row.name.isEmpty())))
        val typed = name.string.trim()
        Suggestions(
            library.map { it.name }
                .filter { typed.isNotEmpty() && it.contains(typed, ignoreCase = true) }
                .sortedBy { !it.startsWith(typed, ignoreCase = true) },
            typed,
            name::setTextAndPlaceCursorAtEnd,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Amount", amount, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            UnitField(row.unit, { onChange(latest.copy(unit = it)) }, Modifier.weight(1f))
        }
        Field("Note", note, placeholder = "e.g. finely chopped")
        Field("Section", section, placeholder = "e.g. For the sauce", keyboard = sentences)
        Suggestions(sections.filter { it != row.section }, section.string, section::setTextAndPlaceCursorAtEnd)
        TickRow(row.optional, "Optional", null, { onChange(latest.copy(optional = !row.optional)) })
        SheetButtons("Add another", enabled = typed.isNotEmpty(), onAnother, onClose, onRemove)
    }
}

/** One step of a recipe. Like [IngredientSheet], it keeps changes as they're typed. */
@Composable
fun StepSheet(
    row: StepRow,
    number: Int,
    ingredients: List<String>,
    upload: Action,
    onChange: (StepRow) -> Unit,
    onPhoto: (Long?) -> Unit,
    onRemove: () -> Unit,
    onAnother: () -> Unit,
    onClose: () -> Unit,
) = Sheet("Step $number", onClose) {
    key(row.key) {
        val text = rememberTextFieldState(row.text)
        val minutes = rememberTextFieldState(row.minutes?.toString().orEmpty())
        val latest by rememberUpdatedState(row)
        KeepChanges(text, minutes) { onChange(latest.copy(text = text.string, minutes = minutes.string.trim().toIntOrNull())) }

        Field("What to do", text, Modifier.focusRequester(rememberFirstFocus(row.text.isEmpty())), lines = 4, keyboard = sentences)
        if (ingredients.isNotEmpty()) {
            Text(
                "Tap an ingredient to put it in the step. Its amount then scales with the servings. " +
                    "For part of it, write the amount after a bar: {{Butter|50 g}}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Chips(ingredients, text::insertLink)
        }
        Field("Minutes", minutes, keyboard = wholeNumber)
        PhotoStrip(listOfNotNull(row.photoId), upload, onAdded = onPhoto, onRemoved = { onPhoto(null) })
        SheetButtons("Add another", enabled = text.text.isNotBlank(), onAnother, onClose, onRemove)
    }
}

/** Adds a list of ingredients copied from somewhere else. */
@Composable
fun PasteSheet(onAdd: (List<ParsedLineDto>) -> Unit, onClose: () -> Unit) = Sheet("Paste ingredients", onClose) {
    val api = LocalLekker.current.api
    val text = rememberTextFieldState()
    val parse = rememberAction()
    Text("One per line, like \"2 tbsp olive oil\" or \"500g beef mince\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Field("Ingredients", text, Modifier.focusRequester(rememberFirstFocus(true)), lines = 8)
    ErrorText(parse.error)
    PrimaryButton(
        "Add ingredients",
        {
            parse.run {
                onAdd(api.post<List<ParsedLineDto>, ParseRequest>("/api/parse-ingredients", ParseRequest(text.string.lines())))
                onClose()
            }
        },
        Modifier.fillMaxWidth(),
        enabled = text.text.isNotBlank(),
        busy = parse.busy,
    )
}

@Composable
private fun SheetButtons(another: String, enabled: Boolean, onAnother: () -> Unit, onDone: () -> Unit, onRemove: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(another, onAnother, Modifier.weight(1f), enabled = enabled)
        PrimaryButton("Done", onDone, Modifier.weight(1f))
    }
    LinkButton("Remove", onRemove, color = MaterialTheme.colorScheme.error)
}

/** Calls [keep] whenever something is typed in one of the [fields]. */
@Composable
private fun KeepChanges(vararg fields: TextFieldState, keep: () -> Unit) {
    val latest by rememberUpdatedState(keep)
    LaunchedEffect(Unit) {
        snapshotFlow { fields.map { it.string } }.collect { latest() }
    }
}

/** Puts the cursor in a field as it appears, when [wanted]. */
@Composable
private fun rememberFirstFocus(wanted: Boolean): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (wanted) focus.requestFocus() }
    return focus
}

/** A few ways to finish what's being typed. Nothing once it's [typed] in full. */
@Composable
private fun Suggestions(options: List<String>, typed: String, onPick: (String) -> Unit) {
    if (options.isEmpty() || options.any { it.equals(typed, ignoreCase = true) }) return
    Chips(options.take(8), onPick)
}

@Composable
private fun Chips(options: List<String>, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { SuggestionChip({ onPick(it) }, { Text(it) }) }
    }
}

/** Links an ingredient where the cursor is, in place of anything selected. */
internal fun TextFieldState.insertLink(name: String) = edit {
    val at = selection
    val link = linkBetween(asCharSequence().subSequence(0, at.min), name, asCharSequence().subSequence(at.max, length))
    replace(at.min, at.max, link)
    selection = TextRange(at.min + link.length)
}
