package app.lekker.client.imports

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.plan.RecipePicker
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.shortDate
import app.lekker.client.ui.theme.link
import app.lekker.imports.ApplyRequest
import app.lekker.imports.ChoiceKind
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportRunDto
import app.lekker.imports.Outcome
import app.lekker.imports.RecipeChoiceRequest
import app.lekker.imports.ReportItem
import app.lekker.imports.ReportSection
import app.lekker.imports.RunProgress
import app.lekker.imports.RunStatus
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

private fun title(kind: ImportKind) = when (kind) {
    ImportKind.RECIPES -> "Recipes"
    ImportKind.MEALS -> "Meal history"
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

/** Whether importing this would still add or change something. */
fun ReportSection.hasWork() = items.any { !it.applied && (it.outcome == Outcome.CREATE || it.outcome == Outcome.UPDATE) }

/** Whether you can still say what happens to this item's recipe. A meal that's already in Lekker keeps its recipe, whatever is chosen. */
fun ReportItem.choosable(kind: ImportKind) = !applied && sourceRecipe != null && when (kind) {
    ImportKind.RECIPES -> outcome != Outcome.SKIP && outcome != Outcome.FAIL
    ImportKind.MEALS -> outcome == Outcome.CREATE
}

/** The recipe to open straight away, when a single one was brought in from a link. */
fun ImportRunDto.onlyRecipe(): Long? {
    if (status != RunStatus.DONE || preview) return null
    val section = report?.sections?.singleOrNull()?.takeIf { it.kind == ImportKind.RECIPES }
    return section?.items?.singleOrNull()?.takeIf { it.outcome != Outcome.FAIL }?.lekkerId
}

/** One import: how far it has got, then what it found or did. */
@Composable
fun ImportRunScreen(id: Long) {
    val navigator = LocalNavigator.current
    val fetched = rememberData<ImportRunDto>("/api/import/runs/$id", "imports")
    val run = fetched.value
    val running = run?.status == RunStatus.RUNNING
    LaunchedEffect(running) {
        // Live updates say how it's getting on too. This is for when they've dropped.
        while (running) {
            delay(2_000)
            fetched.refresh()
        }
    }
    val lekker = LocalLekker.current
    val saving = rememberAction()
    var choosing by remember { mutableStateOf<ReportItem?>(null) }
    val choose = { choice: RecipeChoiceRequest ->
        saving.run {
            lekker.api.put<ImportRunDto, RecipeChoiceRequest>("/api/import/runs/$id/choices", choice)
            fetched.refresh()
        }
    }
    val only = run?.onlyRecipe()
    LaunchedEffect(only) { if (only != null) navigator.replace(RecipeRoute(only)) }

    Page({ Text(run?.let { "${it.providerName} import" } ?: "Import") }, back = navigator::back) { padding ->
        PageList(padding, spacing = 16.dp) {
            if (fetched.error != null) item { ErrorText(fetched.error) }
            if (run == null) {
                if (fetched.error == null) item { CircularProgressIndicator() }
                return@PageList
            }
            item { Text(run.actionName, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val sections = run.report?.sections.orEmpty()
            item(key = "status") {
                when (run.status) {
                    RunStatus.RUNNING -> Progress(run.progress)
                    RunStatus.FAILED -> ErrorText("The import stopped. ${run.error.orEmpty()}")
                    RunStatus.DONE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(Res.drawable.ic_check), null, tint = MaterialTheme.colorScheme.link)
                        Text("Import finished")
                    }
                    RunStatus.PREVIEWED -> Choose(id, sections.filter { it.hasWork() }.map { it.kind })
                }
            }
            if (running) return@PageList
            run.report?.warnings.orEmpty().forEach { warning ->
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(Res.drawable.ic_alert), "Warning", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.link)
                        Text(warning, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (saving.error != null) item(key = "error") { ErrorText(saving.error) }
            sections.forEach { section -> item(key = section.kind.name) { Section(section, { choosing = it }, choose) } }
            if (sections.isEmpty() && run.status != RunStatus.FAILED) item { Text("Nothing was found to import.") }
        }
    }
    val source = choosing?.sourceRecipe
    if (run != null && source != null) ChooseRecipeSheet(run, source, choosing?.name.orEmpty(), choose, { choosing = null })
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
private fun Choose(id: Long, kinds: List<ImportKind>) = Panel {
    val lekker = LocalLekker.current
    val apply = rememberAction()
    if (kinds.isEmpty()) {
        Text("Nothing new to import: everything here is already in Lekker.")
        return@Panel
    }
    fun import(chosen: List<ImportKind>) = apply.run {
        lekker.api.post<ImportRunDto, ApplyRequest>("/api/import/runs/$id/apply", ApplyRequest(chosen))
        lekker.live.changed("imports")
    }
    Text("Here's what would be imported. Nothing has changed yet.")
    if (kinds.size > 1) PrimaryButton("Import all", { import(kinds) }, Modifier.fillMaxWidth(), busy = apply.busy)
    kinds.forEach { kind ->
        SecondaryButton("Import ${title(kind).lowercase()}", { import(listOf(kind)) }, Modifier.fillMaxWidth(), enabled = !apply.busy)
    }
    ErrorText(apply.error)
}

@Composable
private fun Section(section: ReportSection, onChange: (ReportItem) -> Unit, choose: (RecipeChoiceRequest) -> Unit) = Panel {
    Text(title(section.kind), style = MaterialTheme.typography.titleMedium)
    Outcome.entries.forEach { outcome ->
        val items = section.items.filter { it.outcome == outcome }
        if (items.isNotEmpty()) Results(section.kind, outcome, items, onChange, choose)
    }
}

/** Everything with the same outcome, to open and look through. */
@Composable
private fun Results(
    kind: ImportKind,
    outcome: Outcome,
    items: List<ReportItem>,
    onChange: (ReportItem) -> Unit,
    choose: (RecipeChoiceRequest) -> Unit,
) = Column {
    // New recipes on a preview are the ones to look through, however many there are.
    val toCheck = outcome == Outcome.CREATE && (items.size <= 5 || kind == ImportKind.RECIPES && !items[0].applied)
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
    items.take(if (all) items.size else MANY).forEach { Result(kind, it, onChange, choose) }
    if (!all && items.size > MANY) SecondaryButton("Show all ${items.size}", { all = true }, Modifier.fillMaxWidth())
}

private const val MANY = 50

@Composable
private fun Result(kind: ImportKind, item: ReportItem, onChange: (ReportItem) -> Unit, choose: (RecipeChoiceRequest) -> Unit) {
    val navigator = LocalNavigator.current
    val recipe = item.lekkerId.takeIf { kind == ImportKind.RECIPES && item.outcome != Outcome.OMIT }
    val source = item.sourceRecipe.takeIf { item.choosable(kind) }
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
            if (source != null && suggestion != null) {
                Text("Already in Lekker as \"${suggestion.name}\"?", style = MaterialTheme.typography.bodySmall)
                LinkButton("Use that", { choose(RecipeChoiceRequest(source, ChoiceKind.LINK, suggestion.id)) })
            }
        }
        if (source != null) LinkButton("Change", { onChange(item) })
    }
}

/** Leaves the recipe known as [source] out, or points it (and its meals) at one that's already in Lekker. */
@Composable
private fun ChooseRecipeSheet(run: ImportRunDto, source: String, name: String, choose: (RecipeChoiceRequest) -> Unit, onClose: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val items = run.report?.sections.orEmpty().associate { section -> section.kind to section.items.filter { it.sourceRecipe == source } }
    val recipe = items[ImportKind.RECIPES]?.firstOrNull()
    val meals = items[ImportKind.MEALS].orEmpty().count { !it.applied }
    val pick = { kind: ChoiceKind, recipeId: Long? ->
        choose(RecipeChoiceRequest(source, kind, recipeId))
        onClose()
    }
    if (picking) {
        Sheet("Which recipe is it?", onClose, tall = true) { RecipePicker { pick(ChoiceKind.LINK, it.id) } }
        return
    }
    Sheet(recipe?.name ?: name, onClose) {
        if (meals > 0) {
            Text(
                "This changes the ${if (meals == 1) "meal" else "$meals meals"} that ${if (meals == 1) "uses" else "use"} it too.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RowGroup {
            OpenRow("It's a recipe already in Lekker", { picking = true }, "Don't import it. Its meals use the Lekker recipe you pick.")
            OpenRow("Don't import it", { pick(ChoiceKind.OMIT, null) }, "Its meals are saved with just their title.", end = {})
            if (items.values.flatten().any { it.chosen }) {
                OpenRow("Undo my choice", { pick(ChoiceKind.AUTO, null) }, "Import it as the import would have.", end = {})
            }
        }
    }
}
