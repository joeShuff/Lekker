package app.lekker.client.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.lekker.client.recipes.ui.RecipeSearchViewModel
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chevron_down
import app.lekker.client.units.domain.Units
import app.lekker.client.units.domain.commonUnits
import app.lekker.client.units.domain.label
import app.lekker.recipes.RecipeSummary
import org.koin.compose.viewmodel.koinViewModel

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
fun RecipeField(recipe: RecipeSummary?, onSelect: (RecipeSummary?) -> Unit, viewModel: RecipeSearchViewModel = koinViewModel()) {
    if (recipe != null) {
        TapField("Recipe", recipe.name, Res.drawable.ic_chevron_down, { onSelect(null) })
        return
    }
    val matches = viewModel.matches?.take(6)
    Field("Recipe", viewModel.search, placeholder = "Search your recipes")
    ErrorText(viewModel.error)
    if (matches.isNullOrEmpty()) {
        if (matches != null) Text("No recipes found", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
