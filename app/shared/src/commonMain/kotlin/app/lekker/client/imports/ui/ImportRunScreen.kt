package app.lekker.client.imports.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.dayOf
import app.lekker.client.domain.shortDate
import app.lekker.client.plan.ui.RecipePicker
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_alert
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_chevron_down
import app.lekker.client.resources.ic_chevron_up
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.theme.link
import app.lekker.imports.ChoiceKind
import app.lekker.imports.ImportKind
import app.lekker.imports.Outcome
import app.lekker.imports.ReportItem
import app.lekker.imports.ReportSection
import app.lekker.imports.RunProgress
import app.lekker.imports.RunStatus
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private fun title(kind: ImportKind) = when (kind) {
    ImportKind.RECIPES -> "Recipes"
    ImportKind.MEALS -> "Meal history"
    ImportKind.ITEMS -> "Shopping lists"
    ImportKind.PURCHASES -> "Shopping history"
}

/** How an outcome reads, once it has happened and while it's only a preview. */
private fun words(outcome: Outcome, applied: Boolean) = when (outcome) {
    Outcome.CREATE -> if (applied) "imported" else "new"
    Outcome.UPDATE -> if (applied) "replaced" else "to replace"
    Outcome.LINK -> "already in Lekker"
    Outcome.SKIP -> "imported before"
    Outcome.OMIT -> "left out"
    Outcome.FAIL -> if (applied) "failed" else "couldn't be read"
}

/** One import: how far it has got, then what it found or did. */
@Composable
fun ImportRunScreen(id: Long, viewModel: ImportRunViewModel = koinViewModel { parametersOf(id) }) {
    val navigator = LocalNavigator.current
    val run = viewModel.run
    val only = run?.onlyRecipe()
    LaunchedEffect(only) { if (only != null) navigator.replace(RecipeRoute(only)) }

    Page({ Text(run?.let { "${it.providerName} import" } ?: "Import") }, back = navigator::back) { padding ->
        PageList(padding, spacing = 16.dp) {
            if (viewModel.error != null) item { ErrorText(viewModel.error) }
            if (run == null) {
                if (viewModel.error == null) item { CircularProgressIndicator() }
                return@PageList
            }
            item { Text(run.actionName, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val sections = viewModel.sections
            item(key = "status") {
                when (run.status) {
                    RunStatus.RUNNING -> Progress(run.progress)
                    RunStatus.FAILED -> ErrorText("The import stopped. ${run.error.orEmpty()}")
                    RunStatus.DONE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(Res.drawable.ic_check), null, tint = MaterialTheme.colorScheme.link)
                        Text("Import finished")
                    }
                    RunStatus.PREVIEWED -> Choose(viewModel)
                }
            }
            if (viewModel.running) return@PageList
            run.report?.warnings.orEmpty().forEach { warning ->
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(Res.drawable.ic_alert), "Warning", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.link)
                        Text(warning, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (viewModel.saving.error != null) item(key = "error") { ErrorText(viewModel.saving.error) }
            sections.forEach { section -> item(key = section.kind.name) { Section(section, viewModel) } }
            if (sections.isEmpty() && run.status != RunStatus.FAILED) item { Text("Nothing was found to import.") }
        }
    }
    if (viewModel.choosing != null) ChooseRecipe(viewModel)
}

@Composable
private fun Progress(progress: RunProgress?) = Panel {
    val total = progress?.total
    Text((progress?.label ?: "Starting") + if (progress != null && total != null) " · ${progress.done} of $total" else "")
    if (progress != null && total != null && total > 0) {
        LinearProgressIndicator({ progress.done.toFloat() / total }, Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    Text(
        "It carries on if you leave this page.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** After a preview: which of what it found to bring in. */
@Composable
private fun Choose(viewModel: ImportRunViewModel) = Panel {
    val kinds = viewModel.toImport
    val applying = viewModel.applying
    if (kinds.isEmpty()) {
        Text("Nothing new to import: everything here is already in Lekker.")
        return@Panel
    }
    Text("Here's what would be imported. Nothing has changed yet.")
    if (kinds.size > 1) PrimaryButton("Import all", { viewModel.import(kinds) }, Modifier.fillMaxWidth(), busy = applying.busy)
    kinds.forEach { kind ->
        SecondaryButton("Import ${title(kind).lowercase()}", { viewModel.import(listOf(kind)) }, Modifier.fillMaxWidth(), enabled = !applying.busy)
    }
    ErrorText(applying.error)
}

@Composable
private fun Section(section: ReportSection, viewModel: ImportRunViewModel) = Panel {
    Text(title(section.kind), style = MaterialTheme.typography.titleMedium)
    Outcome.entries.forEach { outcome ->
        val items = section.items.filter { it.outcome == outcome }
        if (items.isNotEmpty()) Results(section.kind, outcome, items, viewModel)
    }
}

/** Everything with the same outcome, to open and look through. */
@Composable
private fun Results(kind: ImportKind, outcome: Outcome, items: List<ReportItem>, viewModel: ImportRunViewModel) = Column {
    // New recipes and items on a preview are the ones to look through, however many there are.
    val toCheck = outcome == Outcome.CREATE && (items.size <= 5 || (kind == ImportKind.RECIPES || kind == ImportKind.ITEMS) && !items[0].applied)
    var open by rememberSaveable { mutableStateOf(outcome == Outcome.FAIL || toCheck) }
    var all by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide" else "Show") { open = !open }.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${items.size} ${words(outcome, items.all { it.applied })}",
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
        )
        Icon(painterResource(if (open) Res.drawable.ic_chevron_up else Res.drawable.ic_chevron_down), null, Modifier.size(18.dp))
    }
    if (!open) return@Column
    // An import can hold thousands of meals, which would take a while to draw.
    items.take(if (all) items.size else MANY).forEach { Result(kind, it, viewModel) }
    if (!all && items.size > MANY) SecondaryButton("Show all ${items.size}", { all = true }, Modifier.fillMaxWidth())
}

private const val MANY = 50

@Composable
private fun Result(kind: ImportKind, item: ReportItem, viewModel: ImportRunViewModel) {
    val navigator = LocalNavigator.current
    val recipe = item.lekkerId.takeIf { kind == ImportKind.RECIPES && item.outcome != Outcome.OMIT }
    val choosable = item.choosable(kind)
    val open = if (recipe == null) Modifier else Modifier.clickable { navigator.open(RecipeRoute(recipe)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Column(open.fillMaxWidth().heightIn(min = if (recipe == null) 28.dp else 44.dp), verticalArrangement = Arrangement.Center) {
                val day = item.date?.let { "${shortDate(dayOf(it))} · " }.orEmpty()
                Text(day + item.name, color = if (recipe == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.link)
                item.reason?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val suggestion = item.suggestion
            if (choosable && suggestion != null) {
                Text("Already in Lekker as \"${suggestion.name}\"?", style = MaterialTheme.typography.bodySmall)
                LinkButton("Use that", { viewModel.useSuggestion(item) })
            }
        }
        if (choosable) LinkButton("Change", { viewModel.startChoosing(item) })
    }
}

/** Leaves a recipe out, or points it (and its meals) at one that's already in Lekker. */
@Composable
private fun ChooseRecipe(viewModel: ImportRunViewModel) {
    if (viewModel.picking) {
        Sheet("Which recipe is it?", viewModel::stopChoosing, tall = true) { RecipePicker({ viewModel.choose(ChoiceKind.LINK, it.id) }) }
        return
    }
    Sheet(viewModel.choosingName, viewModel::stopChoosing) {
        val meals = viewModel.choosingMeals
        if (meals > 0) {
            Text(
                "This changes the ${if (meals == 1) "meal" else "$meals meals"} that ${if (meals == 1) "uses" else "use"} it too.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RowGroup {
            OpenRow("It's a recipe already in Lekker", viewModel::pickRecipe, "Don't import it. Its meals use the Lekker recipe you pick.")
            OpenRow("Don't import it", { viewModel.choose(ChoiceKind.OMIT) }, "Its meals are saved with just their title.", end = {})
            if (viewModel.canUndoChoice) {
                OpenRow("Undo my choice", { viewModel.choose(ChoiceKind.AUTO) }, "Import it as the import would have.", end = {})
            }
        }
    }
}
