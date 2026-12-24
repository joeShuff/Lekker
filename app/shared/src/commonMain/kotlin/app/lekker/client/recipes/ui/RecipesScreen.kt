package app.lekker.client.recipes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.ago
import app.lekker.client.domain.dayOf
import app.lekker.client.domain.formatMinutes
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.resources.ic_clock
import app.lekker.client.resources.ic_download
import app.lekker.client.resources.ic_history
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_recipes
import app.lekker.client.ui.FindRecipesRoute
import app.lekker.client.ui.ImportRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeEditRoute
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.Empty
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.theme.link
import app.lekker.recipes.RecipeSummary
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

/** Every recipe, to search and pick from. */
@Composable
fun RecipesScreen(viewModel: RecipesViewModel = koinViewModel()) {
    val navigator = LocalNavigator.current
    val all = viewModel.all
    val shown = viewModel.shown
    val tags = viewModel.tags

    Page(
        { Text("Recipes") },
        actions = {
            LinkButton("Import", { navigator.open(ImportRoute) }, icon = Res.drawable.ic_download)
            LinkButton("New", { navigator.open(RecipeEditRoute()) }, icon = Res.drawable.ic_plus)
        },
    ) { padding ->
        LazyVerticalGrid(
            GridCells.Adaptive(160.dp),
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            wide("search") { Field("Search recipes and ingredients", viewModel.search) }
            wide("find") {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    OpenRow("What can I make with what I have?", { navigator.open(FindRecipesRoute()) }, icon = Res.drawable.ic_chef_hat)
                }
            }
            if (tags.isNotEmpty()) {
                wide("tags") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(viewModel.tag == null, { viewModel.chooseTag(null) }, { Text("All") })
                        tags.forEach { t -> FilterChip(t == viewModel.tag, { viewModel.chooseTag(t) }, { Text(t) }) }
                    }
                }
            }
            wide("sort") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sort by", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilterChip(!viewModel.byEaten, { viewModel.byEaten = false }, { Text("Name") })
                    FilterChip(viewModel.byEaten, { viewModel.byEaten = true }, { Text("Longest since eaten") })
                }
            }
            if (viewModel.error != null) wide("error") { ErrorText(viewModel.error) }
            if (all == null) {
                if (viewModel.error == null) wide("loading") { CircularProgressIndicator() }
            } else if (shown.isEmpty()) {
                wide("empty") { Empty(Res.drawable.ic_recipes, if (all.isEmpty()) "No recipes yet" else "Nothing matches") }
            }
            items(shown, key = { it.id }) { recipe ->
                RecipeCard(recipe, viewModel.ingredientsFound[recipe.id], viewModel.lastEaten[recipe.id]) { navigator.open(RecipeRoute(recipe.id)) }
            }
        }
    }
}

/** A row across the whole grid. */
private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun RecipeCard(recipe: RecipeSummary, has: List<String>?, eaten: String?, onOpen: () -> Unit) {
    Surface(
        onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            Photo(recipe.coverPhotoId, Modifier.fillMaxWidth().aspectRatio(4 / 3f), thumbnail = true)
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(recipe.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val time = formatMinutes(recipe.totalMinutes)
                if (time.isNotEmpty()) Fact(Res.drawable.ic_clock, time)
                if (has != null) {
                    Text(
                        "Has ${has.joinToString(", ")}",
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.link,
                    )
                }
                if (eaten != null) Fact(Res.drawable.ic_history, "Eaten ${ago(dayOf(eaten))}")
            }
        }
    }
}

/** Something small about a recipe, with an icon. */
@Composable
fun Fact(icon: DrawableResource, text: String) {
    val colour = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(14.dp), tint = colour)
        Text(text, style = MaterialTheme.typography.bodySmall, color = colour)
    }
}
