package app.lekker.client.manage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_carrot
import app.lekker.client.resources.ic_package_open
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.LocalNavigator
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.units.Units
import app.lekker.client.units.label
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.ingredients.IngredientInput
import app.lekker.ingredients.MergeRequest
import org.jetbrains.compose.resources.painterResource

/** Which ingredients to show: an aisle's by its id, or one of these. */
private const val ALL = 0L
private const val BULK = -1L
private const val NO_AISLE = -2L

/** Everything the household cooks with or buys. */
@Composable
fun IngredientsScreen() {
    val ingredients = rememberData<List<IngredientDto>>("/api/ingredients", "ingredients")
    val aisles = rememberData<List<CategoryDto>>("/api/categories", "categories").value.orEmpty()
    val search = rememberTextFieldState()
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var editing by remember { mutableStateOf<IngredientDto?>(null) }
    var adding by remember { mutableStateOf(false) }

    val typed = search.string.trim()
    val shown = remember(ingredients.value, typed, filter) {
        ingredients.value.orEmpty().filter { i ->
            (i.name.contains(typed, ignoreCase = true) || i.pluralName?.contains(typed, ignoreCase = true) == true) &&
                when (filter) {
                    ALL -> true
                    BULK -> i.bulkStored
                    NO_AISLE -> i.categoryId == null
                    else -> i.categoryId == filter
                }
        }
    }

    Page(
        { Text("Ingredients") },
        actions = { LinkButton("New", { adding = true }, icon = Res.drawable.ic_plus) },
        back = LocalNavigator.current::back,
    ) { padding ->
        PageList(padding, spacing = 0.dp) {
            item { Field("Search ingredients", search) }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val filters = listOf(ALL to "All", BULK to "Bulk stored") + aisles.map { it.id to it.name } + (NO_AISLE to "No aisle")
                    filters.forEach { (id, name) -> FilterChip(filter == id, { filter = id }, { Text(name) }) }
                }
            }
            if (ingredients.error != null) item { ErrorText(ingredients.error) }
            if (ingredients.value == null) {
                if (ingredients.error == null) item { CircularProgressIndicator() }
            } else if (shown.isEmpty()) {
                item {
                    when {
                        typed.isNotEmpty() -> Empty(Res.drawable.ic_carrot, "Nothing matches")
                        filter == BULK -> Empty(Res.drawable.ic_package_open, "Nothing bulk stored yet", "Open an ingredient and tick Bulk stored.")
                        else -> Empty(
                            Res.drawable.ic_carrot,
                            "No ingredients here",
                            "Ingredients are added here, or automatically when you save a recipe.",
                        )
                    }
                }
            }
            items(shown, key = { it.id }) { ingredient ->
                IngredientRow(ingredient) { editing = ingredient }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    if (adding) IngredientSheet(null, aisles, emptyList()) { adding = false }
    editing?.let { i -> IngredientSheet(i, aisles, ingredients.value.orEmpty().filter { it.id != i.id }) { editing = null } }
}

@Composable
private fun IngredientRow(ingredient: IngredientDto, onOpen: () -> Unit) = OpenRow(
    ingredient.name,
    onOpen,
    details = listOfNotNull(ingredient.categoryName ?: "No aisle", Units[ingredient.defaultUnit]?.label).joinToString(" · "),
) {
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    if (ingredient.bulkStored) Icon(painterResource(Res.drawable.ic_package_open), "Bulk stored", Modifier.size(18.dp), tint = faint)
    if (ingredient.usageCount > 0) Text("used ${ingredient.usageCount}×", style = MaterialTheme.typography.bodySmall, color = faint)
}

/** Adds an ingredient, or changes [ingredient]. It can be merged into one of the [others]. */
@Composable
private fun IngredientSheet(ingredient: IngredientDto?, aisles: List<CategoryDto>, others: List<IngredientDto>, onClose: () -> Unit) =
    Sheet(ingredient?.name ?: "New ingredient", onClose) {
        val lekker = LocalLekker.current
        val save = rememberAction()
        val name = rememberTextFieldState(ingredient?.name.orEmpty())
        val plural = rememberTextFieldState(ingredient?.pluralName.orEmpty())
        val notes = rememberTextFieldState(ingredient?.notes.orEmpty())
        var aisleId by remember { mutableStateOf(ingredient?.categoryId) }
        var unit by remember { mutableStateOf(ingredient?.defaultUnit) }
        var bulk by remember { mutableStateOf(ingredient?.bulkStored == true) }
        var deleting by remember { mutableStateOf(false) }

        fun send(block: suspend () -> Unit) = save.run {
            block()
            lekker.live.changed("ingredients")
            onClose()
        }

        Field("Name", name)
        Field("Plural", plural, placeholder = "Optional, e.g. tomatoes")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerField(
                "Aisle",
                aisles.find { it.id == aisleId }?.name ?: "None",
                listOf(null) + aisles,
                { it?.name ?: "None" },
                { aisleId = it?.id },
                Modifier.weight(1f),
            )
            UnitField(unit, { unit = it }, Modifier.weight(1f), none = "Any")
        }
        TickRow(
            bulk,
            "Bulk stored",
            "You usually have plenty in. When a recipe adds it to a shopping list, it goes under “Check if needed”.",
            { bulk = !bulk },
        )
        Field("Notes", notes, lines = 2)
        ErrorText(save.error)
        PrimaryButton(
            if (ingredient == null) "Add" else "Save",
            {
                send {
                    val input = IngredientInput(
                        name.string.trim(),
                        plural.string.trim().ifEmpty { null },
                        aisleId,
                        unit,
                        notes.string.ifBlank { null },
                        bulk,
                    )
                    if (ingredient == null) {
                        lekker.api.post<Unit, IngredientInput>("/api/ingredients", input)
                    } else {
                        lekker.api.put<Unit, IngredientInput>("/api/ingredients/${ingredient.id}", input)
                    }
                }
            },
            Modifier.fillMaxWidth(),
            enabled = name.text.isNotBlank(),
            busy = save.busy,
        )
        if (ingredient == null) return@Sheet

        if (ingredient.usageCount > 0) {
            Text(
                "Used ${ingredient.usageCount} ${if (ingredient.usageCount == 1) "time" else "times"} in recipes and lists. Renaming updates them all.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Merge(ingredient, others, busy = save.busy) { into ->
            send {
                lekker.api.post<Unit, MergeRequest>("/api/ingredients/${ingredient.id}/merge", MergeRequest(into.id))
                lekker.live.changed("recipes")
            }
        }
        LinkButton("Delete", { deleting = true }, color = MaterialTheme.colorScheme.error)
        if (deleting) {
            Confirm("Delete ${ingredient.name}?", "Delete", { send { lekker.api.delete("/api/ingredients/${ingredient.id}") } }, { deleting = false })
        }
    }

/** For the same thing under two names. */
@Composable
private fun Merge(ingredient: IngredientDto, others: List<IngredientDto>, busy: Boolean, onMerge: (IngredientDto) -> Unit) {
    val text = rememberTextFieldState()
    val into = others.find { it.name.equals(text.string.trim(), ignoreCase = true) }
    var asking by remember { mutableStateOf(false) }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text("Is it a duplicate? Merge it into another ingredient.", style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Field("Merge into", text, Modifier.weight(1f))
        // The space above the box is its label's.
        SecondaryButton(
            "Merge",
            { asking = true },
            Modifier.padding(top = 8.dp),
            enabled = into != null && !busy,
            contentPadding = PaddingValues(horizontal = 16.dp),
        )
    }
    Suggestions(others.map { it.name }, text.string, text::setTextAndPlaceCursorAtEnd)
    if (asking && into != null) {
        Confirm("Turn every ${ingredient.name} into ${into.name}? This can't be undone.", "Merge", { onMerge(into) }, { asking = false })
    }
}
