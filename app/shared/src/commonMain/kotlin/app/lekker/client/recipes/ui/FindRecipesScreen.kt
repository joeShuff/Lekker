package app.lekker.client.recipes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.formatMinutes
import app.lekker.client.recipes.domain.Have
import app.lekker.client.recipes.domain.Match
import app.lekker.client.recipes.domain.shortList
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.resources.ic_clock
import app.lekker.client.resources.ic_close
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.Empty
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.theme.link
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Say what's in the kitchen, and see which recipes use the most of it. [start] is there to begin with. */
@Composable
fun FindRecipesScreen(start: List<Have> = emptyList(), viewModel: FindRecipesViewModel = koinViewModel { parametersOf(start) }) {
    val navigator = LocalNavigator.current
    val haves = viewModel.haves
    val freezer = LocalHousehold.current.features.freezer
    val found = viewModel.found

    Page({ Text("What can I make?") }, back = navigator::back) { padding ->
        PageList(padding) {
            item(key = "search") { Field("Add something you have", viewModel.search, onDone = viewModel::addFirst) }
            if (viewModel.typing && !viewModel.loading) item(key = "options") { Options(viewModel) }
            if (haves.isNotEmpty()) item(key = "haves") { Haves(viewModel) }
            if (freezer && !viewModel.typing && viewModel.stored.isNotEmpty()) item(key = "stored") { Stored(viewModel) }
            if (viewModel.error != null) item(key = "error") { ErrorText(viewModel.error) }
            when {
                viewModel.loading -> if (viewModel.error == null) item(key = "loading") { CircularProgressIndicator() }
                haves.isEmpty() -> if (!viewModel.typing) {
                    item(key = "empty") {
                        Empty(
                            Res.drawable.ic_chef_hat,
                            "What needs using up?",
                            "Add a few things you have, and the recipes that use the most of them come first.",
                        )
                    }
                }
                found.isEmpty() -> item(key = "none") { Empty(Res.drawable.ic_chef_hat, "No recipes use that") }
            }
            found.forEach { (uses, matches) ->
                if (haves.size > 1) {
                    val label = if (uses < haves.size) "Uses $uses of ${haves.size}" else if (uses == 2) "Uses both" else "Uses all $uses"
                    item(key = "uses $uses") { SectionLabel(label) }
                }
                items(matches, key = { it.recipe.id }) { match -> MatchCard(match) { navigator.open(RecipeRoute(match.recipe.id)) } }
            }
            if (found.isNotEmpty() && viewModel.leavesOutBulk) {
                item(key = "note") { Faint("Optional ingredients and ones you store in bulk aren't listed as needed.") }
            }
        }
    }
}

@Composable
private fun Faint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** What the typed text could mean, to tap. */
@Composable
private fun Options(viewModel: FindRecipesViewModel) {
    val options = viewModel.options
    if (options.isEmpty()) {
        Faint(if (viewModel.haves.isEmpty()) "None of your recipes use that." else "No other ingredient in your recipes matches that.")
        return
    }
    RowCard(options, { it.label }) { option ->
        OpenRow(option.label, { viewModel.add(option.have) }, option.detail, Res.drawable.ic_plus, end = {})
    }
}

/** What they have so far. Tapping one takes it out. */
@Composable
private fun Haves(viewModel: FindRecipesViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        viewModel.haves.forEach { have ->
            val name = viewModel.name(have)
            InputChip(
                selected = true,
                onClick = { viewModel.remove(have) },
                label = { Text(name) },
                modifier = Modifier.semantics { contentDescription = "Remove $name" },
                trailingIcon = { Icon(painterResource(Res.drawable.ic_close), null, Modifier.size(16.dp)) },
            )
        }
        if (viewModel.haves.size > 1) LinkButton("Clear", viewModel::clear)
    }
}

@Composable
private fun Stored(viewModel: FindRecipesViewModel) {
    Column {
        SectionLabel("In your storage")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            viewModel.stored.forEach { ingredient ->
                AssistChip(
                    onClick = { viewModel.add(Have.One(ingredient.id)) },
                    label = { Text(ingredient.name) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_plus), null, Modifier.size(16.dp)) },
                )
            }
        }
    }
}

@Composable
private fun MatchCard(match: Match, onOpen: () -> Unit) {
    val recipe = match.recipe
    Surface(
        onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Photo(recipe.coverPhotoId, Modifier.size(72.dp).clip(MaterialTheme.shapes.medium), thumbnail = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(recipe.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val time = formatMinutes(recipe.totalMinutes)
                if (time.isNotEmpty()) Fact(Res.drawable.ic_clock, time)
                Text("Uses ${shortList(match.used)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.link)
                Faint(if (match.missing.isEmpty()) "Needs nothing else" else "Also needs ${shortList(match.missing)}")
            }
        }
    }
}
