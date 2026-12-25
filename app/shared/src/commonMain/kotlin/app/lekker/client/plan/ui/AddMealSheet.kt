package app.lekker.client.plan.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.ago
import app.lekker.client.domain.dayOf
import app.lekker.client.domain.formatMinutes
import app.lekker.client.domain.shortDate
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.slotLabel
import app.lekker.client.recipes.ui.RecipeSearchViewModel
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_freezer
import app.lekker.client.stock.ui.quantityLabel
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.DateField
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.theme.link
import app.lekker.plan.SLOTS
import app.lekker.recipes.RecipeSummary
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Plans a meal. */
@Composable
fun AddMealSheet(onClose: () -> Unit, new: NewMeal) =
    Sheet(if (new.name != null) "Plan ${new.name}" else "Plan a meal for ${shortDate(new.day)}", onClose, tall = new.name == null) {
        val viewModel = koinViewModel<AddMealViewModel> { parametersOf(new) }
        WhenDone(viewModel.adding, onClose)
        if (new.name != null) {
            MealForm(viewModel)
            return@Sheet
        }
        val sources = MealSource.entries.filter { it != MealSource.Freezer || LocalHousehold.current.features.freezer }
        Segments(sources, viewModel.source, { it.label }, viewModel::chooseSource)
        when {
            viewModel.chosen -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                viewModel.recipe?.let { Chosen(viewModel::unchoose) { RecipeRow(it) } }
                viewModel.stockItem?.let { Chosen(viewModel::unchoose) { StockRow(it) } }
                MealForm(viewModel)
            }
            viewModel.source == MealSource.Recipe -> RecipePicker(viewModel::choose)
            else -> {
                ErrorText(viewModel.stockError)
                PickList(viewModel.stock, { it.id }, "Nothing in the freezer yet.", viewModel::choose) { StockRow(it) }
            }
        }
    }

@Composable
private fun ColumnScope.MealForm(viewModel: AddMealViewModel) {
    if (viewModel.isOther) {
        Field(
            "What's on?",
            viewModel.title,
            placeholder = "e.g. Takeaway, Out at Mum's",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
    DaySlotServings(viewModel.day, { viewModel.day = it }, viewModel.slot, { viewModel.slot = it }) { modifier ->
        if (!viewModel.isOther) ServingsField(viewModel.servings, portions = viewModel.stockItem != null, modifier)
    }
    if (viewModel.scaled) {
        Text(
            "The recipe serves ${viewModel.recipe?.servings}. Shopping amounts will be scaled.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ErrorText(viewModel.adding.error)
    PrimaryButton("Add to plan", viewModel::add, Modifier.fillMaxWidth(), enabled = viewModel.ready, busy = viewModel.adding.busy)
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

/** Search and pick a recipe, other than [except]. For a tall [Sheet]. */
@Composable
fun ColumnScope.RecipePicker(onPick: (RecipeSummary) -> Unit, except: Long? = null, viewModel: RecipeSearchViewModel = koinViewModel()) {
    Field("Search recipes", viewModel.search)
    ErrorText(viewModel.error)
    PickList(viewModel.matches?.filter { it.id != except }, { it.id }, "No recipes match.", onPick) { RecipeRow(it) }
}

/** Fills what's left of the sheet, so filtering never moves the search box. [none] is what to say when [items] is empty, not null while they load. */
@Composable
private fun <T : Any> ColumnScope.PickList(items: List<T>?, id: (T) -> Any, none: String, onPick: (T) -> Unit, row: @Composable (T) -> Unit) {
    Surface(Modifier.weight(1f).fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        LazyColumn {
            items(items.orEmpty(), key = id) { item ->
                Box(Modifier.fillMaxWidth().clickable { onPick(item) }.padding(8.dp)) { row(item) }
            }
            if (items?.isEmpty() == true) {
                item { Text(none, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun RecipeRow(recipe: RecipeSummary, viewModel: RecipeSearchViewModel = koinViewModel()) {
    PickRow(
        recipe.name,
        listOfNotNull(formatMinutes(recipe.totalMinutes).ifEmpty { null }, viewModel.lastEaten(recipe)?.let { "Eaten ${ago(it)}" }).joinToString(" · "),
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
