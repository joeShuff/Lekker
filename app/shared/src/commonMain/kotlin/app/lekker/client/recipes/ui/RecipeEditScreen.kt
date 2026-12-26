package app.lekker.client.recipes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.lekker.client.domain.formatMinutes
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_down
import app.lekker.client.resources.ic_paste
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_up
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PhotoStrip
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.units.domain.formatQuantity
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

internal val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
internal val wholeNumber = KeyboardOptions(keyboardType = KeyboardType.Number)

/** Writes a new recipe, or changes the one with this [id]. An id of 0 is for a new one. */
@Composable
fun RecipeEditScreen(id: Long, viewModel: RecipeEditViewModel = koinViewModel { parametersOf(id) }) {
    val navigator = LocalNavigator.current
    val editor = viewModel.editor
    if (editor != null) {
        RecipeEditor(viewModel, editor)
        return
    }
    Page({ Text("Edit recipe") }, back = navigator::back) { padding ->
        PageList(padding) {
            item { if (viewModel.loadingError != null) ErrorText(viewModel.loadingError) else CircularProgressIndicator() }
        }
    }
}

@Composable
private fun RecipeEditor(viewModel: RecipeEditViewModel, editor: RecipeEditor) {
    val navigator = LocalNavigator.current
    val leave: () -> Unit = { if (viewModel.leave()) navigator.back() }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = leave)
    viewModel.savedId?.let { id ->
        LaunchedEffect(id) {
            navigator.back()
            if (viewModel.isNew) navigator.open(RecipeRoute(id))
        }
    }
    val rows = editor.rows

    Page(
        title = { Text(if (viewModel.isNew) "New recipe" else "Edit recipe") },
        back = leave,
        actions = {
            PrimaryButton("Save", viewModel::save, Modifier.padding(end = 12.dp), enabled = viewModel.ready, busy = viewModel.saving.busy)
        },
    ) { padding ->
        PageList(padding, spacing = 16.dp) {
            if (viewModel.saving.error != null) item(key = "error") { ErrorText(viewModel.saving.error) }
            item(key = "about") { AboutPanel(editor) }
            item(key = "photos") {
                Panel {
                    Heading("Photos")
                    PhotoStrip(
                        rows.photoIds,
                        viewModel.uploading,
                        viewModel::addPhotos,
                        editor::removePhoto,
                        editor::makeCover,
                    )
                }
            }
            item(key = "ingredients") {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Heading("Ingredients", Modifier.weight(1f))
                        LinkButton("Paste list", viewModel::startPasting, icon = Res.drawable.ic_paste)
                    }
                    val system = LocalHousehold.current.unitSystem
                    EditableRows(
                        rows.ingredients,
                        { it.key },
                        onMove = editor::moveIngredient,
                        onOpen = { editor.open(it.key) },
                    ) { row, _ ->
                        Text(listOf(formatQuantity(row.amount, row.unit, system, 1.0), row.name).filter { it.isNotEmpty() }.joinToString(" "))
                        Details(row.note, row.section, if (row.optional) "optional" else "")
                    }
                    SecondaryButton("Add ingredient", editor::addIngredient, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus)
                }
            }
            item(key = "method") {
                Panel {
                    Heading("Method")
                    EditableRows(
                        rows.steps,
                        { it.key },
                        onMove = editor::moveStep,
                        onOpen = { editor.open(it.key) },
                    ) { row, index ->
                        val colours = MaterialTheme.colorScheme
                        Text(buildAnnotatedString { appendRichText("${index + 1}. ${readable(row.text)}", colours) }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Details(formatMinutes(row.minutes), if (row.photoId != null) "photo" else "")
                    }
                    SecondaryButton("Add step", editor::addStep, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus)
                }
            }
            item(key = "more") {
                Panel {
                    Field("Notes", editor.notes, lines = 3, keyboard = sentences)
                    Field("Source link", editor.source, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
                }
            }
            item(key = "save") { PrimaryButton("Save recipe", viewModel::save, Modifier.fillMaxWidth(), enabled = viewModel.ready, busy = viewModel.saving.busy) }
        }
    }

    editor.openIngredient?.let { IngredientSheet(viewModel, editor, it) }
    editor.openStep?.let { StepSheet(viewModel, editor, it) }
    if (viewModel.pasting) PasteSheet(viewModel)
    if (viewModel.askingToLeave) Confirm("Leave without saving this recipe?", "Leave", navigator::back, { viewModel.askingToLeave = false })
}

@Composable
private fun AboutPanel(editor: RecipeEditor) = Panel {
    Field("Name", editor.name, keyboard = sentences)
    Field("Description", editor.description, lines = 2, keyboard = sentences)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Serves", editor.servings, Modifier.weight(1f), keyboard = wholeNumber)
        Field("Prep min", editor.prep, Modifier.weight(1f), keyboard = wholeNumber)
        Field("Cook min", editor.cook, Modifier.weight(1f), keyboard = wholeNumber)
    }
    Field("Tags", editor.tags, hint = "Comma separated, e.g. pasta, freezable, quick")
}

/** Rows to tap and change, with buttons to move them up and down. */
@Composable
private fun <T> EditableRows(
    rows: List<T>,
    id: (T) -> Int,
    onMove: (from: Int, to: Int) -> Unit,
    onOpen: (T) -> Unit,
    content: @Composable (row: T, index: Int) -> Unit,
) {
    if (rows.isEmpty()) return
    Column {
        rows.forEachIndexed { index, row ->
            key(id(row)) {
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clickable(onClickLabel = "Change") { onOpen(row) }.heightIn(min = 52.dp).padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) { content(row, index) }
                    MoveButton(Res.drawable.ic_up, "Move up", enabled = index > 0) { onMove(index, index - 1) }
                    MoveButton(Res.drawable.ic_down, "Move down", enabled = index < rows.lastIndex) { onMove(index, index + 1) }
                }
            }
        }
    }
}

@Composable
private fun MoveButton(icon: DrawableResource, label: String, enabled: Boolean, onClick: () -> Unit) =
    IconButton(onClick, Modifier.width(40.dp), enabled = enabled) { Icon(painterResource(icon), label, Modifier.size(18.dp)) }

@Composable
private fun Details(vararg details: String) {
    val shown = details.filter { it.isNotBlank() }
    if (shown.isEmpty()) return
    Text(shown.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
