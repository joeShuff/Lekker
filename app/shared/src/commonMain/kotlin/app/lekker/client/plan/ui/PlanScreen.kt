package app.lekker.client.plan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.lifecycle.compose.LifecycleStartEffect
import app.lekker.client.domain.dayLabel
import app.lekker.client.domain.joinNames
import app.lekker.client.domain.plus
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.dayInSentence
import app.lekker.client.plan.domain.slotLabel
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_calendar
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_chevron_left
import app.lekker.client.resources.ic_chevron_right
import app.lekker.client.resources.ic_leaf
import app.lekker.client.resources.ic_message
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_shopping
import app.lekker.client.resources.ic_sparkles
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.Picker
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.theme.fresh
import app.lekker.client.ui.theme.link
import app.lekker.client.usesoon.ui.UseSoon
import app.lekker.plan.MealDto
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

/** The meals planned for the coming days. */
@Composable
fun PlanScreen(viewModel: PlanViewModel = koinViewModel()) {
    LifecycleStartEffect(viewModel) {
        viewModel.returned()
        onStopOrDispose { }
    }
    val today = viewModel.today
    val count = viewModel.count
    val start = viewModel.days.start

    val scroll = rememberScrollState()
    val drag = rememberDragToDay(scroll)

    Page(
        title = { Text("Meal plan") },
        actions = { if (LocalHousehold.current.features.shopping) LinkButton("Shop", { viewModel.shopping = true }, icon = Res.drawable.ic_shopping) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).dragPage(drag), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.verticalScroll(scroll).widthIn(max = 672.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(viewModel::showEarlier) { Icon(painterResource(Res.drawable.ic_chevron_left), "Previous $count days") }
                    Text(
                        "${shortDate(start)} – ${shortDate(viewModel.days.endInclusive)}",
                        Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    IconButton(viewModel::showLater) { Icon(painterResource(Res.drawable.ic_chevron_right), "Next $count days") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Picker(
                        "how many days to show",
                        "Show $count days",
                        dayOptions,
                        { "$it days" },
                        viewModel::showDays,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (start != today) LinkButton("Back to today", { viewModel.show(today) }, icon = Res.drawable.ic_calendar)
                }
                val planned = viewModel.meals
                if (!planned.isNullOrEmpty()) {
                    Text(
                        "Press and hold a meal, then drag it to another day to move it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                UseSoon()
                if (viewModel.canFill) SecondaryButton("Fill my week", { viewModel.filling = true }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_sparkles)
                ErrorText(viewModel.error)
                if (planned == null) {
                    if (viewModel.error == null) CircularProgressIndicator()
                } else {
                    repeat(count) { index ->
                        val day = start + index
                        key(day) {
                            DisposableEffect(drag, day) { onDispose { drag.remove(day) } }
                            DayCard(
                                day,
                                today,
                                planned.filter { it.day == day },
                                viewModel::usesUp,
                                drag,
                                onAdd = { viewModel.addingOn = day },
                                onOpen = viewModel::open,
                                onDrop = viewModel::drop,
                            )
                        }
                    }
                }
            }
            drag.meal?.let { meal ->
                Surface(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset { drag.position.round() }
                        .width(with(LocalDensity.current) { drag.width.toDp() })
                        .rotate(2f),
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                    shadowElevation = 12.dp,
                ) {
                    MealCard(meal, viewModel.usesUp(meal))
                }
            }
        }
    }

    viewModel.addingOn?.let { AddMealSheet(onClose = { viewModel.addingOn = null }, NewMeal(day = it)) }
    viewModel.openMeal?.let { MealSheet(it, viewModel::closeMeal) }
    if (viewModel.filling) FillWeekSheet(viewModel.days, onClose = { viewModel.filling = false })
    if (viewModel.shopping) PlanShopping(viewModel.days, onClose = { viewModel.shopping = false })
    viewModel.clash?.let { c ->
        Sheet("Swap or combine?", viewModel::cancelMove) {
            Text("${dayLabel(c.day)} already has ${c.others.joinToString(" and ") { it.title }} for ${c.meal.slot}.")
            val movers = if (c.others.size > 1) "they move" else "${c.others[0].title} moves"
            PrimaryButton("Swap: $movers to ${dayInSentence(c.meal.day, today)}", { viewModel.settleClash(swap = true) }, Modifier.fillMaxWidth())
            SecondaryButton("Combine: have both on ${dayInSentence(c.day, today)}", { viewModel.settleClash(swap = false) }, Modifier.fillMaxWidth())
            LinkButton("Cancel", viewModel::cancelMove, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DayCard(
    day: LocalDate,
    today: LocalDate,
    meals: List<MealDto>,
    usesUp: (MealDto) -> List<String>,
    drag: DragToDay,
    onAdd: () -> Unit,
    onOpen: (MealDto) -> Unit,
    onDrop: (MealDto, LocalDate) -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val target = drag.over == day && drag.meal?.day != day
    Surface(
        Modifier.fillMaxWidth().dropDay(drag, day).alpha(if (day < today && !target) 0.7f else 1f),
        shape = MaterialTheme.shapes.large,
        color = if (target) colours.primaryContainer else colours.surfaceContainer,
        border = BorderStroke(if (target) 2.dp else 1.dp, if (target || day == today) colours.primary else colours.outlineVariant),
    ) {
        Column(Modifier.padding(bottom = if (meals.isEmpty()) 0.dp else 8.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(dayLabel(day, today)) }
                        withStyle(SpanStyle(color = colours.onSurfaceVariant)) { append(" ${shortDate(day)}") }
                    },
                    Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onAdd) {
                    Icon(painterResource(Res.drawable.ic_plus), "Plan a meal for ${dayLabel(day, today)}", Modifier.size(20.dp), tint = colours.link)
                }
            }
            meals.forEach { meal ->
                key(meal.id) {
                    Box(
                        Modifier
                            .padding(horizontal = 8.dp)
                            .alpha(if (drag.meal?.id == meal.id) 0.3f else 1f)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(onClickLabel = "Details") { onOpen(meal) }
                            .draggableMeal(drag, meal) { onDrop(meal, it) },
                    ) {
                        MealCard(meal, usesUp(meal))
                    }
                }
            }
        }
    }
}

/** A planned meal's picture and details, in the plan and while it's being dragged. */
@Composable
private fun MealCard(meal: MealDto, usesUp: List<String>) {
    val colours = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val square = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)
        if (meal.recipeId != null) {
            Photo(meal.coverPhotoId, square, thumbnail = true)
        } else {
            Box(square.background(colours.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(painterResource(Res.drawable.ic_calendar), null, Modifier.size(20.dp), tint = colours.outline)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                meal.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (meal.done) colours.outline else colours.onSurface,
                textDecoration = if (meal.done) TextDecoration.LineThrough else null,
            )
            val details = listOfNotNull(
                slotLabel(meal.slot).takeIf { meal.slot != "dinner" },
                "freezer".takeIf { meal.stockItemId != null },
                meal.servings?.let { "$it ${if (meal.stockItemId != null) "portions" else "servings"}" },
                meal.note?.ifBlank { null },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (details.isNotEmpty()) {
                    Text(
                        details.joinToString(" · "),
                        Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = colours.onSurfaceVariant,
                    )
                }
                if (!meal.comment.isNullOrBlank() || meal.photoIds.isNotEmpty()) {
                    Icon(painterResource(Res.drawable.ic_message), "Has a comment or photo", Modifier.size(12.dp), tint = colours.link)
                }
            }
            if (usesUp.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_leaf), null, Modifier.size(12.dp), tint = colours.fresh)
                    Text(
                        "Uses the ${joinNames(usesUp, 3)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = colours.fresh,
                    )
                }
            }
        }
        if (meal.done) Icon(painterResource(Res.drawable.ic_check), "Eaten", Modifier.size(20.dp), tint = colours.primary)
    }
}
