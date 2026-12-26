package app.lekker.client.manage.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lekker.client.recipes.domain.recipeCount
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_carrot
import app.lekker.client.resources.ic_package_open
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.IngredientRecipesRoute
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.Empty
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.Suggestions
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.components.UnitField
import app.lekker.client.ui.components.string
import app.lekker.client.units.domain.Units
import app.lekker.client.units.domain.label
import app.lekker.ingredients.IngredientDto
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Everything the household cooks with or buys. */
@Composable
fun IngredientsScreen(viewModel: IngredientsViewModel = koinViewModel()) {
    val shown = viewModel.shown

    Page(
        { Text("Ingredients") },
        actions = { LinkButton("New", { viewModel.adding = true }, icon = Res.drawable.ic_plus) },
        back = LocalNavigator.current::back,
    ) { padding ->
        PageList(padding, spacing = 0.dp) {
            item { Field("Search ingredients", viewModel.search) }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    viewModel.filters.forEach { (filter, name) -> FilterChip(viewModel.filter == filter, { viewModel.filter = filter }, { Text(name) }) }
                }
            }
            if (viewModel.error != null) item { ErrorText(viewModel.error) }
            if (viewModel.loading) {
                if (viewModel.error == null) item { CircularProgressIndicator() }
            } else if (shown.isEmpty()) {
                item {
                    when {
                        viewModel.search.text.isNotBlank() -> Empty(Res.drawable.ic_carrot, "Nothing matches")
                        viewModel.filter == IngredientFilter.BulkStored -> Empty(Res.drawable.ic_package_open, "Nothing bulk stored yet", "Open an ingredient and tick Bulk stored.")
                        else -> Empty(
                            Res.drawable.ic_carrot,
                            "No ingredients here",
                            "Ingredients are added here, or automatically when you save a recipe.",
                        )
                    }
                }
            }
            items(shown, key = { it.id }) { ingredient ->
                IngredientRow(ingredient) { viewModel.editing = ingredient }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    if (viewModel.adding) IngredientSheet(null) { viewModel.adding = false }
    viewModel.editing?.let { IngredientSheet(it) { viewModel.editing = null } }
}

@Composable
private fun IngredientRow(ingredient: IngredientDto, onOpen: () -> Unit) = OpenRow(
    ingredient.name,
    onOpen,
    details = listOfNotNull((ingredient.categoryName ?: "No aisle").takeIf { LocalHousehold.current.features.shopping }, Units[ingredient.defaultUnit]?.label).joinToString(" · ").ifEmpty { null },
) {
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    if (ingredient.bulkStored) Icon(painterResource(Res.drawable.ic_package_open), "Bulk stored", Modifier.size(18.dp), tint = faint)
    if (ingredient.usageCount > 0) {
        val navigator = LocalNavigator.current
        val count = recipeCount(ingredient.usageCount)
        LinkButton(
            count,
            { navigator.open(IngredientRecipesRoute(ingredient.id)) },
            Modifier.semantics { contentDescription = "$count with ${ingredient.name}" },
        )
    }
}

/** Adds an ingredient, or changes this one. */
@Composable
private fun IngredientSheet(ingredient: IngredientDto?, onClose: () -> Unit) = Sheet(ingredient?.name ?: "New ingredient", onClose) {
    val viewModel = koinViewModel<IngredientViewModel> { parametersOf(ingredient) }
    WhenDone(viewModel.saving, onClose)
    val shopping = LocalHousehold.current.features.shopping
    Field("Name", viewModel.name)
    Field("Plural", viewModel.plural, placeholder = "Optional, e.g. tomatoes")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (shopping) PickerField(
            "Aisle",
            viewModel.aisle?.name ?: "None",
            listOf(null) + viewModel.aisles,
            { it?.name ?: "None" },
            viewModel::chooseAisle,
            Modifier.weight(1f),
        )
        UnitField(viewModel.unit, { viewModel.unit = it }, Modifier.weight(1f), none = "Any")
    }
    TickRow(
        viewModel.bulkStored,
        "Bulk stored",
        "You usually have plenty in. " +
            if (shopping) "When a recipe adds it to a shopping list, it goes under “Check if needed”." else "“What can I make?” doesn't list it as needed.",
        { viewModel.bulkStored = !viewModel.bulkStored },
    )
    Field("Notes", viewModel.notes, lines = 2)
    ErrorText(viewModel.saving.error)
    PrimaryButton(
        if (ingredient == null) "Add" else "Save",
        viewModel::save,
        Modifier.fillMaxWidth(),
        enabled = viewModel.ready,
        busy = viewModel.saving.busy,
    )
    if (ingredient == null) return@Sheet

    if (ingredient.usageCount > 0) {
        Text(
            "Used in ${recipeCount(ingredient.usageCount)}. Renaming updates ${if (ingredient.usageCount == 1) "it" else "them all"}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Merge(ingredient, viewModel)
    LinkButton("Delete", { viewModel.askingToDelete = true }, color = MaterialTheme.colorScheme.error)
    if (viewModel.askingToDelete) {
        Confirm("Delete ${ingredient.name}?", "Delete", viewModel::delete, { viewModel.askingToDelete = false })
    }
}

/** For the same thing under two names. */
@Composable
private fun Merge(ingredient: IngredientDto, viewModel: IngredientViewModel) {
    val into = viewModel.mergeInto
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text("Is it a duplicate? Merge it into another ingredient.", style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Field("Merge into", viewModel.mergeName, Modifier.weight(1f))
        // The space above the box is its label's.
        SecondaryButton(
            "Merge",
            { viewModel.askingToMerge = true },
            Modifier.padding(top = 8.dp),
            enabled = into != null && !viewModel.saving.busy,
            contentPadding = PaddingValues(horizontal = 16.dp),
        )
    }
    Suggestions(viewModel.otherNames, viewModel.mergeName.string, viewModel.mergeName::setTextAndPlaceCursorAtEnd)
    if (viewModel.askingToMerge && into != null) {
        Confirm(
            "Turn every ${ingredient.name} into ${into.name}? This can't be undone.",
            "Merge",
            viewModel::merge,
            { viewModel.askingToMerge = false },
        )
    }
}
