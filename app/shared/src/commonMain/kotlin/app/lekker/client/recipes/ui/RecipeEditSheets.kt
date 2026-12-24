package app.lekker.client.recipes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.plan.ui.RecipePicker
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.resources.ic_close
import app.lekker.client.ui.components.Chips
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PhotoStrip
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.Suggestions
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.components.UnitField
import app.lekker.client.ui.components.string
import app.lekker.client.ui.theme.link
import app.lekker.client.units.domain.editable
import app.lekker.recipes.MadeFrom
import org.jetbrains.compose.resources.painterResource

/** One ingredient of a recipe. Changes are kept as they're typed, so closing it any way at all loses nothing. */
@Composable
fun IngredientSheet(viewModel: RecipeEditViewModel, editor: RecipeEditor, row: IngredientRow) = Sheet("Ingredient", editor::closeRow) {
    // Adding another reuses the sheet, starting afresh.
    key(row.key) {
        val name = rememberTextFieldState(row.name)
        val amount = rememberTextFieldState(row.amount?.editable().orEmpty())
        val note = rememberTextFieldState(row.note)
        val section = rememberTextFieldState(row.section)
        KeepChanges(name, amount, note, section) { viewModel.typeIngredient(row.key, name.string, amount.string, note.string, section.string) }

        Field("Ingredient", name, Modifier.focusRequester(rememberFirstFocus(row.name.isEmpty())))
        val typed = name.string.trim()
        Suggestions(viewModel.knownNames, typed, name::setTextAndPlaceCursorAtEnd)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Amount", amount, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            UnitField(row.unit, { unit -> editor.changeIngredient(row.key) { it.copy(unit = unit) } }, Modifier.weight(1f))
        }
        Field("Note", note, placeholder = "e.g. finely chopped")
        Field("Section", section, placeholder = "e.g. For the sauce", keyboard = sentences)
        if (section.text.isEmpty()) Chips(editor.otherSections(row), section::setTextAndPlaceCursorAtEnd)
        TickRow(row.optional, "Optional", null, { editor.changeIngredient(row.key) { it.copy(optional = !it.optional) } })
        val from = row.madeFrom
        if (from == null) {
            LinkButton("Make it from a recipe", { viewModel.pickingRecipe = true }, icon = Res.drawable.ic_chef_hat)
        } else {
            key(from.recipeId) { MadeFromFields(editor, row.key, from) }
        }
        SheetButtons("Add another", enabled = typed.isNotEmpty(), editor::addIngredient, editor::closeRow) { editor.removeIngredient(row.key) }
    }
}

/** The recipe an ingredient can be made from, and how much of it that takes. */
@Composable
private fun MadeFromFields(editor: RecipeEditor, row: Int, from: MadeFrom) {
    val servings = rememberTextFieldState(from.servings.editable())
    KeepChanges(servings) { editor.typeMadeFrom(row, servings.string) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(Res.drawable.ic_chef_hat), null, tint = MaterialTheme.colorScheme.link)
        Text("Made from ${from.name}", Modifier.weight(1f))
        Field("Servings", servings, Modifier.width(112.dp), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        IconButton({ editor.changeIngredient(row) { it.copy(madeFrom = null) } }) {
            Icon(painterResource(Res.drawable.ic_close), "Unlink the recipe")
        }
    }
}

/** Picks the recipe that the open ingredient can be made from. */
@Composable
fun MadeFromSheet(viewModel: RecipeEditViewModel) = Sheet("Make it from which recipe?", { viewModel.pickingRecipe = false }, tall = true) {
    RecipePicker(viewModel::makeFrom, except = viewModel.id)
}

/** One step of a recipe. Like [IngredientSheet], it keeps changes as they're typed. */
@Composable
fun StepSheet(viewModel: RecipeEditViewModel, editor: RecipeEditor, row: StepRow) = Sheet("Step ${editor.rows.steps.indexOf(row) + 1}", editor::closeRow) {
    key(row.key) {
        val text = rememberTextFieldState(row.text)
        val minutes = rememberTextFieldState(row.minutes?.toString().orEmpty())
        KeepChanges(text, minutes) { editor.typeStep(row.key, text.string, minutes.string) }

        Field("What to do", text, Modifier.focusRequester(rememberFirstFocus(row.text.isEmpty())), lines = 4, keyboard = sentences)
        val ingredients = editor.ingredientNames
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
        PhotoStrip(
            listOfNotNull(row.photoId),
            viewModel.uploading,
            onPicked = { viewModel.setStepPhoto(row.key, it) },
            onRemoved = { editor.changeStep(row.key) { it.copy(photoId = null) } },
        )
        SheetButtons("Add another", enabled = text.text.isNotBlank(), editor::addStep, editor::closeRow) { editor.removeStep(row.key) }
    }
}

/** Adds a list of ingredients copied from somewhere else. */
@Composable
fun PasteSheet(viewModel: RecipeEditViewModel) = Sheet("Paste ingredients", viewModel::stopPasting) {
    Text("One per line, like \"2 tbsp olive oil\" or \"500g beef mince\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Field("Ingredients", viewModel.pasted, Modifier.focusRequester(rememberFirstFocus(true)), lines = 8)
    ErrorText(viewModel.parsing.error)
    PrimaryButton(
        "Add ingredients",
        viewModel::addPasted,
        Modifier.fillMaxWidth(),
        enabled = viewModel.pasted.text.isNotBlank(),
        busy = viewModel.parsing.busy,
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

/** Links an ingredient where the cursor is, in place of anything selected. */
internal fun TextFieldState.insertLink(name: String) = edit {
    val at = selection
    val link = linkBetween(asCharSequence().subSequence(0, at.min), name, asCharSequence().subSequence(at.max, length))
    replace(at.min, at.max, link)
    selection = TextRange(at.min + link.length)
}
