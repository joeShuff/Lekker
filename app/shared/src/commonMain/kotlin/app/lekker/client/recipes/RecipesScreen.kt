package app.lekker.client.recipes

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
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_clock
import app.lekker.client.resources.ic_download
import app.lekker.client.resources.ic_history
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_recipes
import app.lekker.client.ui.ImportRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeEditRoute
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.ago
import app.lekker.client.ui.components.Empty
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.string
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.formatMinutes
import app.lekker.plan.LastEaten
import app.lekker.recipes.RecipeSummary
import app.lekker.recipes.TagCount
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Every recipe, to search and pick from. */
@Composable
fun RecipesScreen() {
    val navigator = LocalNavigator.current
    val recipes = rememberData<List<RecipeSummary>>("/api/recipes", "recipes")
    val tags = rememberData<List<TagCount>>("/api/recipe-tags", "recipes").value.orEmpty().map { it.tag }
    val history = rememberData<List<LastEaten>>("/api/meal-plan/last-eaten", "plan").value
    val lastEaten = remember(history) { history.orEmpty().associate { it.recipeId to it.date } }
    val search = rememberTextFieldState()
    var chosenTag by rememberSaveable { mutableStateOf<String?>(null) }
    var byEaten by rememberSaveable { mutableStateOf(false) }

    val all = recipes.value
    val tag = chosenTag?.takeIf { it in tags }
    val shown = remember(all, search.string, tag, byEaten, lastEaten) {
        all.orEmpty().matching(search.string, tag).let { if (byEaten) it.longestSinceEaten(lastEaten) else it }
    }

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
            wide("search") { Field("Search recipes", search) }
            if (tags.isNotEmpty()) {
                wide("tags") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(tag == null, { chosenTag = null }, { Text("All") })
                        tags.forEach { t -> FilterChip(t == tag, { chosenTag = t.takeIf { it != tag } }, { Text(t) }) }
                    }
                }
            }
            wide("sort") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sort by", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilterChip(!byEaten, { byEaten = false }, { Text("Name") })
                    FilterChip(byEaten, { byEaten = true }, { Text("Longest since eaten") })
                }
            }
            if (recipes.error != null) wide("error") { ErrorText(recipes.error) }
            if (all == null) {
                if (recipes.error == null) wide("loading") { CircularProgressIndicator() }
            } else if (shown.isEmpty()) {
                wide("empty") { Empty(Res.drawable.ic_recipes, if (all.isEmpty()) "No recipes yet" else "Nothing matches") }
            }
            items(shown, key = { it.id }) { recipe ->
                RecipeCard(recipe, lastEaten[recipe.id]) { navigator.open(RecipeRoute(recipe.id)) }
            }
        }
    }
}

/** A row across the whole grid. */
private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Recipes with [text] in their name, description or tags, and [tag] if there is one. */
fun List<RecipeSummary>.matching(text: String, tag: String?): List<RecipeSummary> {
    val term = text.trim()
    fun String.has() = contains(term, ignoreCase = true)
    return filter { r -> (tag == null || tag in r.tags) && (r.name.has() || r.tags.any { it.has() } || r.description?.has() == true) }
}

/** Longest since eaten first. Ones never eaten go at the end. */
fun List<RecipeSummary>.longestSinceEaten(lastEaten: Map<Long, String>) = sortedBy { lastEaten[it.id] ?: "9999" }

@Composable
private fun RecipeCard(recipe: RecipeSummary, eaten: String?, onOpen: () -> Unit) {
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
