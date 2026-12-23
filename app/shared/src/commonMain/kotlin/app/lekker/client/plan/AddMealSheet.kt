package app.lekker.client.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalHousehold
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.offline.AddMeal
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_freezer
import app.lekker.client.stock.quantityLabel
import app.lekker.client.ui.ago
import app.lekker.client.ui.components.DateField
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.formatMinutes
import app.lekker.client.ui.shortDate
import app.lekker.client.ui.theme.link
import app.lekker.client.ui.today
import app.lekker.plan.LastEaten
import app.lekker.plan.MealInput
import app.lekker.plan.SLOTS
import app.lekker.recipes.RecipeSummary
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource

private enum class Source(val label: String) { Recipe("Recipe"), Freezer("Freezer"), Other("Other") }

/** Plans a meal. Pass a recipe, for so many [servings], or something from the freezer to plan that. Otherwise you pick. */
@Composable
fun AddMealSheet(
    onClose: () -> Unit,
    day: LocalDate = today(),
    recipe: RecipeSummary? = null,
    servings: Int? = null,
    stockItem: StockItemDto? = null,
) {
    val fixed = recipe?.name ?: stockItem?.name
    Sheet(if (fixed != null) "Plan $fixed" else "Plan a meal for ${shortDate(day)}", onClose, tall = fixed == null) {
        var source by remember { mutableStateOf(if (stockItem != null) Source.Freezer else Source.Recipe) }
        var chosenRecipe by remember { mutableStateOf(recipe) }
        var chosenStock by remember { mutableStateOf(stockItem) }

        if (fixed == null) {
            Segments(Source.entries, source, { it.label }, {
                source = it
                chosenRecipe = null
                chosenStock = null
            })
        }
        // Pick first. The day, meal and servings follow once something is chosen.
        val r = chosenRecipe
        val s = chosenStock
        when {
            source == Source.Recipe && r == null -> RecipePicker { chosenRecipe = it }
            source == Source.Freezer && s == null -> StockPicker { chosenStock = it }
            else -> Column(
                if (fixed == null) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (fixed == null) {
                    if (r != null) Chosen({ chosenRecipe = null }) { RecipeRow(r) }
                    if (s != null) Chosen({ chosenStock = null }) { StockRow(s) }
                }
                MealForm(day, r, servings ?: r?.servings, s, onClose)
            }
        }
    }
}

@Composable
private fun ColumnScope.MealForm(
    firstDay: LocalDate,
    recipe: RecipeSummary?,
    firstServings: Int?,
    stockItem: StockItemDto?,
    onDone: () -> Unit,
) {
    val lekker = LocalLekker.current
    val add = rememberAction()
    var day by remember { mutableStateOf(firstDay) }
    var slot by remember { mutableStateOf("dinner") }
    val title = rememberTextFieldState()
    val servings = rememberTextFieldState(if (stockItem != null) "2" else firstServings?.toString().orEmpty())
    val other = recipe == null && stockItem == null

    if (other) {
        Field(
            "What's on?",
            title,
            placeholder = "e.g. Takeaway, Out at Mum's",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
    DaySlotServings(day, { day = it }, slot, { slot = it }) { modifier ->
        if (!other) ServingsField(servings, portions = stockItem != null, modifier)
    }
    val number = servings.string.trim().toIntOrNull()
    if (recipe != null && number != null && number != recipe.servings) {
        Text(
            "The recipe serves ${recipe.servings}. Shopping amounts will be scaled.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ErrorText(add.error)
    PrimaryButton(
        "Add to plan",
        {
            add.run {
                val input = MealInput(
                    date = day.toString(),
                    slot = slot,
                    title = title.string.takeIf { other },
                    recipeId = recipe?.id,
                    stockItemId = stockItem?.id,
                    servings = number.takeIf { !other },
                )
                val name = recipe?.name ?: stockItem?.name ?: title.string.trim()
                val row = input.toMeal(name, recipe?.coverPhotoId ?: stockItem?.recipeCoverPhotoId, recipe?.id ?: stockItem?.recipeId)
                lekker.outbox.save(AddMeal(input, row))
                onDone()
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !other || title.text.isNotBlank(),
        busy = add.busy,
    )
}

/** The day and slot of a meal, with room for its servings beside them. */
@Composable
fun DaySlotServings(
    day: LocalDate,
    onDay: (LocalDate) -> Unit,
    slot: String,
    onSlot: (String) -> Unit,
    servings: @Composable (Modifier) -> Unit,
) {
    DateField("Day", day, onDay)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickerField("Meal", slotLabel(slot), SLOTS, ::slotLabel, onSlot, Modifier.weight(1f))
        servings(Modifier.weight(1f))
    }
}

@Composable
fun ServingsField(state: TextFieldState, portions: Boolean, modifier: Modifier) =
    Field(if (portions) "Portions" else "Servings", state, modifier, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))

/** Search and pick a recipe. For a tall [Sheet]. */
@Composable
fun ColumnScope.RecipePicker(onPick: (RecipeSummary) -> Unit) {
    val recipes = rememberData<List<RecipeSummary>>("/api/recipes", "recipes")
    val search = rememberTextFieldState()
    val term = search.string.trim()
    val matches = recipes.value.orEmpty().filter { it.name.contains(term, ignoreCase = true) }
    Field("Search recipes", search)
    ErrorText(recipes.error)
    PickList(matches, { it.id }, if (recipes.value == null) null else "No recipes match.", onPick) { RecipeRow(it) }
}

@Composable
private fun ColumnScope.StockPicker(onPick: (StockItemDto) -> Unit) {
    val stock = rememberData<List<StockItemDto>>("/api/stock", "stock")
    ErrorText(stock.error)
    PickList(
        stock.value.orEmpty().filter { it.unit == null },
        { it.id },
        if (stock.value == null) null else "Nothing in the freezer yet.",
        onPick,
    ) { StockRow(it) }
}

/** Fills what's left of the sheet, so filtering never moves the search box. [none] is what to say when it's empty. */
@Composable
private fun <T : Any> ColumnScope.PickList(items: List<T>, id: (T) -> Any, none: String?, onPick: (T) -> Unit, row: @Composable (T) -> Unit) {
    Surface(Modifier.weight(1f).fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        LazyColumn {
            items(items, key = id) { item ->
                Box(Modifier.fillMaxWidth().clickable { onPick(item) }.padding(8.dp)) { row(item) }
            }
            if (items.isEmpty() && none != null) {
                item { Text(none, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun RecipeRow(recipe: RecipeSummary) {
    val eaten = rememberData<List<LastEaten>>("/api/meal-plan/last-eaten", "plan").value?.find { it.recipeId == recipe.id }
    PickRow(
        recipe.name,
        listOfNotNull(formatMinutes(recipe.totalMinutes).ifEmpty { null }, eaten?.let { "Eaten ${ago(dayOf(it.date))}" }).joinToString(" · "),
    ) { Photo(recipe.coverPhotoId, it, thumbnail = true) }
}

@Composable
private fun StockRow(item: StockItemDto) = PickRow(
    item.name,
    "${quantityLabel(item.quantity, item.unit, LocalHousehold.current.unitSystem)} · put away ${shortDate(dayOf(item.addedAt))}",
) { modifier ->
    Box(modifier.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(painterResource(Res.drawable.ic_freezer), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.link)
    }
}

@Composable
private fun PickRow(name: String, details: String, image: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        image(Modifier.size(56.dp).clip(MaterialTheme.shapes.small))
        Column(Modifier.weight(1f)) {
            Text(name)
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** What was picked, with a way back to the list. */
@Composable
private fun Chosen(onChange: () -> Unit, row: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { row() }
            LinkButton("Change", onChange)
        }
    }
}
