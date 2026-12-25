package app.lekker.client.usesoon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.lekker.client.domain.joinNames
import app.lekker.client.domain.lowerFirst
import app.lekker.client.domain.today
import app.lekker.client.domain.upperFirst
import app.lekker.client.plan.domain.dayInSentence
import app.lekker.client.recipes.domain.Have
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_chevron_right
import app.lekker.client.resources.ic_clock
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_leaf
import app.lekker.client.resources.ic_minus
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_utensils
import app.lekker.client.ui.FindRecipesRoute
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.theme.fresh
import app.lekker.client.usesoon.domain.Dealt
import app.lekker.client.usesoon.domain.aboutText
import app.lekker.client.usesoon.domain.daysText
import app.lekker.client.usesoon.domain.groupByDay
import app.lekker.client.usesoon.domain.haves
import app.lekker.client.usesoon.domain.summary
import app.lekker.client.usesoon.domain.whyText
import app.lekker.usesoon.UseSoonItem
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

/** A card saying what to eat first, which opens the whole list. Nothing shows when nothing needs eating. */
@Composable
fun UseSoon(viewModel: UseSoonViewModel = koinViewModel()) {
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.sendUsed() } }
    val navigator = LocalNavigator.current
    val toEat = viewModel.toEat
    if (toEat.isNotEmpty()) {
        val fresh = MaterialTheme.colorScheme.fresh
        Surface({ viewModel.open = true }, shape = MaterialTheme.shapes.large, color = fresh.copy(alpha = 0.12f), contentColor = MaterialTheme.colorScheme.onSurface) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_leaf), null, Modifier.size(24.dp), tint = fresh)
                Column(Modifier.weight(1f)) {
                    Text("Use soon", style = MaterialTheme.typography.titleSmall)
                    Text(summary(toEat), style = MaterialTheme.typography.bodyMedium)
                }
                Icon(painterResource(Res.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = fresh)
            }
        }
    }
    if (!viewModel.open) return
    val find = { haves: List<Have> ->
        viewModel.close()
        navigator.open(FindRecipesRoute(haves.map(Have::toText)))
    }
    val chosen = viewModel.chosen
    if (chosen == null) UseSoonSheet(viewModel, find) else ItemSheet(viewModel, chosen, find)
}

@Composable
private fun Faint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun UseSoonSheet(viewModel: UseSoonViewModel, onFind: (List<Have>) -> Unit) = Sheet("Use soon", viewModel::close, tall = true) {
    val toEat = viewModel.toEat
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Faint("Guessed from when you ticked things off. Always go by the date on the pack.")
        ErrorText(viewModel.error)
        if (toEat.isEmpty()) Text("Nothing needs eating soon.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        groupByDay(toEat).forEach { (day, items) ->
            Section(day) { RowCard(items, { "${it.source} ${it.id}" }) { ItemRow(it, onOpen = { viewModel.chosen = it }, onUsed = { viewModel.use(it) }) } }
        }
        Covered(viewModel)
        if (viewModel.hidden.isNotEmpty()) {
            Section("Never shown") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    viewModel.hidden.forEach { name ->
                        AssistChip(
                            onClick = { viewModel.showAgain(name) },
                            label = { Text(upperFirst(name)) },
                            modifier = Modifier.semantics { contentDescription = "Show $name again" },
                            leadingIcon = { Icon(painterResource(Res.drawable.ic_plus), null, Modifier.size(16.dp)) },
                        )
                    }
                }
            }
        }
    }
    // Under the list, so there's always time to undo.
    if (viewModel.used.isNotEmpty()) UndoBar(viewModel)
    val wanted = haves(toEat)
    if (wanted.isNotEmpty()) {
        val these = if (wanted.size == 1) "this" else "these"
        PrimaryButton("Find a meal that uses $these", { onFind(wanted) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column {
    SectionLabel(title)
    content()
}

@Composable
private fun ItemRow(item: UseSoonItem, onOpen: () -> Unit, onUsed: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val name = upperFirst(item.name)
    Column(Modifier.weight(1f).clickable(onClickLabel = "Choices", onClick = onOpen).padding(start = 16.dp, top = 8.dp, bottom = 8.dp)) {
        Text(name)
        Faint(whyText(item))
        item.meal?.let { Faint("${it.title} isn't until ${dayInSentence(LocalDate.parse(it.date), today())}") }
    }
    LinkButton("Used", onUsed, Modifier.semantics { contentDescription = "$name is used up" }, icon = Res.drawable.ic_check)
}

/** What a planned meal will use in time. */
@Composable
private fun Covered(viewModel: UseSoonViewModel) {
    val covered = viewModel.covered
    if (covered.isEmpty()) return
    Section("Already in a meal") {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                covered.forEach { (meal, items) ->
                    val names = upperFirst(joinNames(items.map { lowerFirst(it.name) }))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(Res.drawable.ic_leaf), null, Modifier.padding(top = 2.dp).size(16.dp), tint = MaterialTheme.colorScheme.fresh)
                        Text("$names: ${meal.title}, ${dayInSentence(LocalDate.parse(meal.date), today())}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Faint("These clear themselves once the meal has passed.")
            }
        }
    }
}

@Composable
private fun UndoBar(viewModel: UseSoonViewModel) {
    val used = viewModel.used
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.inverseSurface) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (used.size == 1) "${upperFirst(used[0].name)} used up" else "${used.size} things used up",
                Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            LinkButton("Undo", viewModel::undo, color = MaterialTheme.colorScheme.inversePrimary)
        }
    }
}

/** What to do about one thing, and how long it keeps from now on. Closing it goes back to the list. */
@Composable
private fun ItemSheet(viewModel: UseSoonViewModel, item: UseSoonItem, onFind: (List<Have>) -> Unit) =
    Sheet(upperFirst(item.name), { viewModel.chosen = null }) {
        Text(aboutText(item))
        PrimaryButton("Used it up", { viewModel.use(item) }, Modifier.fillMaxWidth())
        if (LocalHousehold.current.features.freezer) SecondaryButton("Put it in the freezer", { viewModel.deal(item, Dealt.Frozen) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_freezer)
        SecondaryButton("Still fine, ask me in 2 days", { viewModel.deal(item, Dealt.Snoozed) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_clock)
        val wanted = haves(listOf(item))
        if (wanted.isNotEmpty()) SecondaryButton("Find a meal that uses it", { onFind(wanted) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_utensils)
        KeepDays(item, viewModel::changeKeepDays)
        LinkButton("Never show ${lowerFirst(item.keepName)} here", { viewModel.hide(item) }, Modifier.fillMaxWidth())
    }

@Composable
private fun KeepDays(item: UseSoonItem, onChange: (Int) -> Unit) {
    val days = item.keepDays
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("How long ${lowerFirst(item.keepName)} ${if (item.recipeId != null) "keep" else "should last"}")
                Faint("Remembered for next time")
            }
            IconButton({ onChange(days - 1) }, enabled = days > 1) { Icon(painterResource(Res.drawable.ic_minus), "One day less", Modifier.size(18.dp)) }
            Text(daysText(days), Modifier.widthIn(min = 56.dp), textAlign = TextAlign.Center)
            IconButton({ onChange(days + 1) }, enabled = days < 60) { Icon(painterResource(Res.drawable.ic_plus), "One day more", Modifier.size(18.dp)) }
        }
    }
}
