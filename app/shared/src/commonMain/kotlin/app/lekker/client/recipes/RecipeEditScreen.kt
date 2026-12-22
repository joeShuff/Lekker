package app.lekker.client.recipes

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
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import app.lekker.client.LocalHousehold
import app.lekker.client.LocalLekker
import app.lekker.client.data.lekkerJson
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_down
import app.lekker.client.resources.ic_paste
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_up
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.formatMinutes
import app.lekker.client.units.formatQuantity
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeInput
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
internal val wholeNumber = KeyboardOptions(keyboardType = KeyboardType.Number)

/** Writes a new recipe, or changes one if there's an [id]. */
@Composable
fun RecipeEditScreen(id: Long?) {
    if (id == null) {
        RecipeEditor(null)
        return
    }
    val fetched = rememberData<RecipeDetail>("/api/recipes/$id", "recipes")
    val recipe = fetched.value
    if (recipe != null) {
        RecipeEditor(recipe)
    } else {
        val navigator = LocalNavigator.current
        Page({ Text("Edit recipe") }, back = navigator::back) { padding ->
            PageList(padding) {
                item { if (fetched.error != null) ErrorText(fetched.error) else CircularProgressIndicator() }
            }
        }
    }
}

/** The plain text boxes. Each keeps what's typed when the phone puts the app away. */
private class RecipeTexts(
    val name: TextFieldState,
    val description: TextFieldState,
    val servings: TextFieldState,
    val prep: TextFieldState,
    val cook: TextFieldState,
    val tags: TextFieldState,
    val notes: TextFieldState,
    val source: TextFieldState,
) {
    fun toInput(rows: RecipeRows) = RecipeInput(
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
}

@Composable
private fun rememberTexts(recipe: RecipeDetail?) = RecipeTexts(
    name = rememberTextFieldState(recipe?.name.orEmpty()),
    description = rememberTextFieldState(recipe?.description.orEmpty()),
    servings = rememberTextFieldState((recipe?.servings ?: 4).toString()),
    prep = rememberTextFieldState(recipe?.prepMinutes?.toString().orEmpty()),
    cook = rememberTextFieldState(recipe?.cookMinutes?.toString().orEmpty()),
    tags = rememberTextFieldState(recipe?.tags.orEmpty().joinToString(", ")),
    notes = rememberTextFieldState(recipe?.notes.orEmpty()),
    source = rememberTextFieldState(recipe?.sourceUrl.orEmpty()),
)

private val rowsSaver = Saver<RecipeRows, String>({ lekkerJson.encodeToString(it) }, { lekkerJson.decodeFromString(it) })

@Composable
private fun RecipeEditor(recipe: RecipeDetail?) {
    val lekker = LocalLekker.current
    val navigator = LocalNavigator.current
    val texts = rememberTexts(recipe)
    var rows by rememberSaveable(stateSaver = rowsSaver) { mutableStateOf(recipe?.toRows() ?: RecipeRows()) }
    // What it looked like to begin with, to tell whether there's anything to lose.
    val before = rememberSaveable { lekkerJson.encodeToString(texts.toInput(rows)) }
    val save = rememberAction()
    val upload = rememberAction()
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    fun leave() {
        if (lekkerJson.encodeToString(texts.toInput(rows)) == before) navigator.back() else leaving = true
    }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = ::leave)

    fun addIngredient() {
        val tidy = rows.tidied()
        val row = IngredientRow(tidy.nextKey(), section = tidy.ingredients.lastOrNull()?.section.orEmpty())
        rows = tidy.copy(ingredients = tidy.ingredients + row)
        editing = row.key
    }

    fun addStep() {
        val tidy = rows.tidied()
        val row = StepRow(tidy.nextKey())
        rows = tidy.copy(steps = tidy.steps + row)
        editing = row.key
    }

    fun closeRow() {
        rows = rows.tidied()
        editing = null
    }

    fun submit() = save.run {
        val input = texts.toInput(rows.tidied())
        val saved = if (recipe == null) {
            lekker.api.post<RecipeDetail, RecipeInput>("/api/recipes", input)
        } else {
            lekker.api.put<RecipeDetail, RecipeInput>("/api/recipes/${recipe.id}", input)
        }
        lekker.live.changed("recipes")
        lekker.live.changed("ingredients")
        navigator.back()
        if (recipe == null) navigator.open(RecipeRoute(saved.id))
    }
    val ready = texts.name.text.isNotBlank() && !upload.busy

    Page(
        title = { Text(if (recipe == null) "New recipe" else "Edit recipe") },
        back = ::leave,
        actions = {
            PrimaryButton("Save", ::submit, Modifier.padding(end = 12.dp), enabled = ready, busy = save.busy)
        },
    ) { padding ->
        PageList(padding, spacing = 16.dp) {
            if (save.error != null) item(key = "error") { ErrorText(save.error) }
            item(key = "about") { AboutPanel(texts) }
            item(key = "photos") {
                Panel {
                    Heading("Photos")
                    PhotoStrip(
                        rows.photoIds,
                        upload,
                        onAdded = { rows = rows.copy(photoIds = rows.photoIds + it) },
                        onRemoved = { rows = rows.copy(photoIds = rows.photoIds - it) },
                        onCover = { rows = rows.copy(photoIds = listOf(it) + (rows.photoIds - it)) },
                    )
                }
            }
            item(key = "ingredients") {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Heading("Ingredients", Modifier.weight(1f))
                        LinkButton("Paste list", { pasting = true }, icon = Res.drawable.ic_paste)
                    }
                    val system = LocalHousehold.current.unitSystem
                    EditableRows(
                        rows.ingredients,
                        { it.key },
                        onMove = { from, to -> rows = rows.copy(ingredients = rows.ingredients.moved(from, to)) },
                        onOpen = { editing = it.key },
                    ) { row, _ ->
                        Text(listOf(formatQuantity(row.amount, row.unit, system, 1.0), row.name).filter { it.isNotEmpty() }.joinToString(" "))
                        Details(row.note, row.section, if (row.optional) "optional" else "")
                    }
                    SecondaryButton("Add ingredient", ::addIngredient, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus)
                }
            }
            item(key = "method") {
                Panel {
                    Heading("Method")
                    EditableRows(
                        rows.steps,
                        { it.key },
                        onMove = { from, to -> rows = rows.copy(steps = rows.steps.moved(from, to)) },
                        onOpen = { editing = it.key },
                    ) { row, index ->
                        val colours = MaterialTheme.colorScheme
                        Text(buildAnnotatedString { appendRichText("${index + 1}. ${readable(row.text)}", colours) }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Details(formatMinutes(row.minutes), if (row.photoId != null) "photo" else "")
                    }
                    SecondaryButton("Add step", ::addStep, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus)
                }
            }
            item(key = "more") {
                Panel {
                    Field("Notes", texts.notes, lines = 3, keyboard = sentences)
                    Field("Source link", texts.source, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
                }
            }
            item(key = "save") { PrimaryButton("Save recipe", ::submit, Modifier.fillMaxWidth(), enabled = ready, busy = save.busy) }
        }
    }

    rows.ingredients.find { it.key == editing }?.let { row ->
        IngredientSheet(
            row,
            sections = rows.ingredients.map { it.section }.filter { it.isNotBlank() }.distinct(),
            onChange = { rows = rows.with(it) },
            onRemove = {
                rows = rows.copy(ingredients = rows.ingredients.filter { it.key != row.key })
                closeRow()
            },
            onAnother = ::addIngredient,
            onClose = ::closeRow,
        )
    }
    rows.steps.find { it.key == editing }?.let { row ->
        StepSheet(
            row,
            number = rows.steps.indexOf(row) + 1,
            ingredients = rows.ingredients.map { it.name.trim() }.distinct(),
            upload,
            onChange = { rows = rows.with(it) },
            onPhoto = { photo -> rows.steps.find { it.key == row.key }?.let { rows = rows.with(it.copy(photoId = photo)) } },
            onRemove = {
                rows = rows.copy(steps = rows.steps.filter { it.key != row.key })
                closeRow()
            },
            onAnother = ::addStep,
            onClose = ::closeRow,
        )
    }
    if (pasting) PasteSheet({ rows = rows.plus(it) }, { pasting = false })
    if (leaving) Confirm("Leave without saving this recipe?", "Leave", navigator::back, { leaving = false })
}

@Composable
private fun AboutPanel(texts: RecipeTexts) = Panel {
    Field("Name", texts.name, keyboard = sentences)
    Field("Description", texts.description, lines = 2, keyboard = sentences)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Serves", texts.servings, Modifier.weight(1f), keyboard = wholeNumber)
        Field("Prep min", texts.prep, Modifier.weight(1f), keyboard = wholeNumber)
        Field("Cook min", texts.cook, Modifier.weight(1f), keyboard = wholeNumber)
    }
    Field("Tags", texts.tags, hint = "Comma separated, e.g. pasta, freezable, quick")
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
