package app.lekker.client.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalHousehold
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_clock
import app.lekker.client.resources.ic_external
import app.lekker.client.resources.ic_history
import app.lekker.client.resources.ic_minus
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_trash
import app.lekker.client.resources.ic_users
import app.lekker.client.ui.KeepScreenOn
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.ago
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.formatMinutes
import app.lekker.client.units.formatQuantity
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import org.jetbrains.compose.resources.painterResource

/** A recipe to cook from. Keeps the screen on while it's open. */
@Composable
fun RecipeScreen(id: Long) {
    KeepScreenOn()
    val lekker = LocalLekker.current
    val navigator = LocalNavigator.current
    val fetched = rememberData<RecipeDetail>("/api/recipes/$id", "recipes")
    val history = rememberData<List<MealDto>>("/api/meal-plan/history?recipeId=$id", "plan").value.orEmpty()
    val remove = rememberAction()
    var removing by remember { mutableStateOf(false) }
    val recipe = fetched.value

    // How many it's being cooked for, and what's been ticked off, while the page is open.
    var chosenServings by rememberSaveable { mutableIntStateOf(0) }
    var have by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var done by rememberSaveable { mutableStateOf(emptyList<Long>()) }

    Page(
        title = {},
        back = navigator::back,
        actions = {
            if (recipe != null) IconButton({ removing = true }) { Icon(painterResource(Res.drawable.ic_trash), "Delete") }
        },
    ) { padding ->
        PageList(padding, spacing = 16.dp) {
            if (recipe == null) {
                item { if (fetched.error != null) ErrorText(fetched.error) else CircularProgressIndicator() }
                return@PageList
            }
            val servings = if (chosenServings > 0) chosenServings else recipe.servings
            val scale = servings.toDouble() / recipe.servings
            if (recipe.photoIds.isNotEmpty()) item(key = "photos") { Photos(recipe) }
            item(key = "about") { About(recipe, history.firstOrNull()?.date) }
            if (remove.error != null || fetched.error != null) item(key = "error") { ErrorText(remove.error ?: fetched.error) }
            item(key = "actions") { RecipeActions(recipe, servings) }
            item(key = "ingredients") {
                Ingredients(recipe, servings, scale, have, onServings = { chosenServings = it }, onToggle = { have = have.toggled(it) })
            }
            if (recipe.steps.isNotEmpty()) item(key = "method") { Method(recipe, scale, done, onToggle = { done = done.toggled(it) }) }
            recipe.notes?.ifBlank { null }?.let { notes ->
                item(key = "notes") {
                    Panel {
                        Heading("Notes")
                        Text(buildAnnotatedString { appendRichText(notes, MaterialTheme.colorScheme) })
                    }
                }
            }
            recipe.sourceUrl?.ifBlank { null }?.let { url ->
                item(key = "source") {
                    val browser = LocalUriHandler.current
                    LinkButton("Original recipe", { browser.openUri(url) }, icon = Res.drawable.ic_external)
                }
            }
            if (history.isNotEmpty()) item(key = "history") { RecipeHistory(history) }
            recipe.createdBy?.let { who ->
                item(key = "by") {
                    Text("Added by $who", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (removing && recipe != null) {
        Confirm("Delete ${recipe.name}?", "Delete", {
            remove.run {
                lekker.api.delete("/api/recipes/$id")
                lekker.live.changed("recipes")
                navigator.back()
            }
        }, { removing = false })
    }
}

private fun List<Long>.toggled(id: Long) = if (id in this) this - id else this + id

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Photos(recipe: RecipeDetail) {
    val pager = rememberPagerState { recipe.photoIds.size }
    HorizontalPager(pager, pageSpacing = 8.dp) { page ->
        Photo(recipe.photoIds[page], Modifier.fillMaxWidth().aspectRatio(4 / 3f).clip(MaterialTheme.shapes.large), description = recipe.name)
    }
}

@Composable
private fun About(recipe: RecipeDetail, lastEaten: String?) {
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(recipe.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        recipe.description?.ifBlank { null }?.let { Text(it, color = faint) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val times = listOf("Prep" to recipe.prepMinutes, "Cook" to recipe.cookMinutes)
            times.forEach { (name, minutes) ->
                val time = formatMinutes(minutes)
                if (time.isNotEmpty()) Text("$name $time", style = MaterialTheme.typography.bodySmall, color = faint)
            }
            val total = formatMinutes(recipe.totalMinutes)
            if (total.isNotEmpty()) Fact(Res.drawable.ic_clock, total)
            if (lastEaten != null) Fact(Res.drawable.ic_history, "Eaten ${ago(dayOf(lastEaten))}")
        }
        if (recipe.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                recipe.tags.forEach { tag ->
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(tag, Modifier.padding(8.dp, 2.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Ingredients(
    recipe: RecipeDetail,
    servings: Int,
    scale: Double,
    have: List<Long>,
    onServings: (Int) -> Unit,
    onToggle: (Long) -> Unit,
) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("Ingredients", Modifier.weight(1f))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ onServings(servings - 1) }, enabled = servings > 1) {
                        Icon(painterResource(Res.drawable.ic_minus), "Fewer servings", Modifier.size(18.dp))
                    }
                    Row(
                        Modifier.semantics(mergeDescendants = true) { contentDescription = "Serves $servings" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(painterResource(Res.drawable.ic_users), null, Modifier.size(16.dp))
                        Text("$servings", style = MaterialTheme.typography.labelLarge)
                    }
                    IconButton({ onServings(servings + 1) }) {
                        Icon(painterResource(Res.drawable.ic_plus), "More servings", Modifier.size(18.dp))
                    }
                }
            }
        }
        recipe.ingredients.groupBy { it.section }.forEach { (section, lines) ->
            Column {
                if (section != null) {
                    Text(section, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                lines.forEach { line -> IngredientRow(line, scale, line.id in have) { onToggle(line.id) } }
            }
        }
    }
}

@Composable
private fun IngredientRow(line: RecipeIngredientDto, scale: Double, have: Boolean, onToggle: () -> Unit) {
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    val strike = if (have) TextDecoration.LineThrough else null
    Row(
        Modifier.fillMaxWidth().toggleable(have) { onToggle() }.padding(vertical = 8.dp).alpha(if (have) 0.5f else 1f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            formatQuantity(line.amount, line.unit, LocalHousehold.current.unitSystem, scale),
            Modifier.width(80.dp),
            textAlign = TextAlign.End,
            fontWeight = FontWeight.Medium,
            textDecoration = strike,
        )
        Text(
            buildAnnotatedString {
                append(line.nameFor(line.amount?.times(scale), line.unit))
                withStyle(SpanStyle(color = faint)) {
                    line.note?.ifBlank { null }?.let { append(", $it") }
                    if (line.optional) append(" (optional)")
                }
            },
            Modifier.weight(1f),
            textDecoration = strike,
        )
    }
}

@Composable
private fun Method(recipe: RecipeDetail, scale: Double, done: List<Long>, onToggle: (Long) -> Unit) {
    val colours = MaterialTheme.colorScheme
    val system = LocalHousehold.current.unitSystem
    Panel {
        Heading("Method")
        recipe.steps.forEachIndexed { index, step ->
            val ticked = step.id in done
            Column(Modifier.alpha(if (ticked) 0.4f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = if (ticked) "Not done" else "Done") { onToggle(step.id) },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(Modifier.size(28.dp), shape = CircleShape, color = if (ticked) colours.surfaceVariant else colours.primary) {
                        Box(contentAlignment = Alignment.Center) { Text("${index + 1}", style = MaterialTheme.typography.labelLarge) }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(remember(step, recipe, scale, colours) { stepText(step.text, recipe.ingredients, system, scale, colours) })
                        val time = formatMinutes(step.minutes)
                        if (time.isNotEmpty()) Fact(Res.drawable.ic_clock, time)
                    }
                }
                if (step.photoId != null) {
                    Photo(step.photoId, Modifier.padding(start = 40.dp).fillMaxWidth().aspectRatio(16 / 9f).clip(MaterialTheme.shapes.medium))
                }
            }
        }
    }
}
