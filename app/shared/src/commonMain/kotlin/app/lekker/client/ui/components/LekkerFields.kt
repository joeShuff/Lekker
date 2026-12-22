package app.lekker.client.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chevron_down
import app.lekker.client.units.Units
import app.lekker.client.units.commonUnits
import app.lekker.client.units.label
import app.lekker.recipes.RecipeSummary

/** Picks a unit by its code, or null for [none]. */
@Composable
fun UnitField(code: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, none: String = "–") = PickerField(
    "Unit",
    Units[code]?.label ?: none,
    listOf(null) + commonUnits + (Units.all - commonUnits.toSet()),
    name = { it?.label ?: none },
    onSelect = { onSelect(it?.code) },
    modifier,
)

/** Finds a recipe by typing part of its name. */
@Composable
fun RecipeField(recipe: RecipeSummary?, onSelect: (RecipeSummary?) -> Unit) {
    if (recipe != null) {
        TapField("Recipe", recipe.name, Res.drawable.ic_chevron_down, { onSelect(null) })
        return
    }
    val recipes = rememberData<List<RecipeSummary>>("/api/recipes", "recipes")
    val search = rememberTextFieldState()
    val words = search.string.lowercase().split(' ').filter { it.isNotEmpty() }
    val matches = recipes.value.orEmpty().filter { r -> words.all { it in r.name.lowercase() } }.take(6)
    Field("Recipe", search, placeholder = "Search your recipes")
    ErrorText(recipes.error)
    if (matches.isEmpty()) {
        if (recipes.value != null) Text("No recipes found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    RowCard(matches, { it.id }) { r ->
        Row(
            Modifier.fillMaxWidth().clickable { onSelect(r) }.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Photo(r.coverPhotoId, Modifier.size(40.dp).clip(MaterialTheme.shapes.small), thumbnail = true)
            Text(r.name)
        }
    }
}
