package app.lekker.client.plan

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_calendar
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_chevron_left
import app.lekker.client.resources.ic_chevron_right
import app.lekker.client.resources.ic_message
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_shopping
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.Picker
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.dayLabel
import app.lekker.client.ui.plus
import app.lekker.client.ui.shortDate
import app.lekker.client.ui.theme.link
import app.lekker.client.ui.today
import app.lekker.plan.MealDto
import app.lekker.plan.MoveRequest
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource

private const val DAYS = "plan.days"
private val dayOptions = listOf(3, 5, 7, 10, 14, 21, 28)

/** A meal dropped on a day that already has one in the same slot. */
private class Clash(val meal: MealDto, val day: LocalDate, val others: List<MealDto>)

/** The meals planned for the coming days. */
@Composable
fun PlanScreen() {
    val lekker = LocalLekker.current
    val today = today()
    var startText by rememberSaveable { mutableStateOf<String?>(null) }
    val start = startText?.let(LocalDate::parse) ?: today
    var count by remember { mutableStateOf(lekker.preferences[DAYS]?.toInt()?.takeIf { it in dayOptions } ?: 7) }
    val end = start + (count - 1)
    fun show(day: LocalDate) {
        startText = day.toString().takeIf { day != today }
    }

    val meals = rememberData<List<MealDto>>("/api/meal-plan?from=$start&to=$end", "plan")
    var addingOn by remember { mutableStateOf<LocalDate?>(null) }
    var openMeal by remember { mutableStateOf<MealDto?>(null) }
    var shopping by remember { mutableStateOf(false) }
    var clash by remember { mutableStateOf<Clash?>(null) }

    fun move(meal: MealDto, day: LocalDate, swap: Boolean) = meals.change({ it.moving(meal, day, swap) }) {
        lekker.api.post<MealDto, MoveRequest>("/api/meal-plan/${meal.id}/move", MoveRequest(day.toString(), swap))
    }

    fun drop(meal: MealDto, day: LocalDate) {
        if (day == meal.day) return
        val others = meals.value.orEmpty().filter { it.day == day && it.slot == meal.slot }
        if (others.isEmpty()) move(meal, day, swap = false) else clash = Clash(meal, day, others)
    }

    val scroll = rememberScrollState()
    val drag = rememberDragToDay(scroll)

    Page(
        title = { Text("Meal plan") },
        actions = { LinkButton("Shop", { shopping = true }, icon = Res.drawable.ic_shopping) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).dragPage(drag), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.verticalScroll(scroll).widthIn(max = 672.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ show(start + -count) }) { Icon(painterResource(Res.drawable.ic_chevron_left), "Previous $count days") }
                    Text(
                        "${shortDate(start)} – ${shortDate(end)}",
                        Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    IconButton({ show(start + count) }) { Icon(painterResource(Res.drawable.ic_chevron_right), "Next $count days") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Picker("how many days to show", "Show $count days", dayOptions, { "$it days" }, {
                        count = it
                        lekker.preferences[DAYS] = it.toLong()
                    }, style = MaterialTheme.typography.bodyMedium)
                    if (start != today) LinkButton("Back to today", { show(today) }, icon = Res.drawable.ic_calendar)
                }
                val planned = meals.value
                if (!planned.isNullOrEmpty()) {
                    Text(
                        "Press and hold a meal, then drag it to another day to move it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ErrorText(meals.error)
                if (planned == null) {
                    if (meals.error == null) CircularProgressIndicator()
                } else {
                    repeat(count) { index ->
                        val day = start + index
                        key(day) {
                            DisposableEffect(drag, day) { onDispose { drag.remove(day) } }
                            DayCard(
                                day,
                                today,
                                planned.filter { it.day == day },
                                drag,
                                onAdd = { addingOn = day },
                                onOpen = { openMeal = it },
                                onDrop = ::drop,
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
                    MealCard(meal)
                }
            }
        }
    }

    addingOn?.let { AddMealSheet(onClose = { addingOn = null }, day = it) }
    // The latest copy, so a comment or photo added from the sheet shows straight away.
    openMeal?.let { open -> MealSheet(meals.value?.find { it.id == open.id } ?: open, onClose = { openMeal = null }) }
    if (shopping) {
        // Shop for what's left of the days on show: from today if it's one of them.
        PlanShopping(if (today in start..end) today else start, end, meals.value.orEmpty(), onClose = { shopping = false })
    }
    clash?.let { c ->
        val decide = { swap: Boolean ->
            move(c.meal, c.day, swap)
            clash = null
        }
        Sheet("Swap or combine?", { clash = null }) {
            Text("${dayLabel(c.day)} already has ${c.others.joinToString(" and ") { it.title }} for ${c.meal.slot}.")
            val movers = if (c.others.size > 1) "they move" else "${c.others[0].title} moves"
            PrimaryButton("Swap: $movers to ${dayInSentence(c.meal.day, today)}", { decide(true) }, Modifier.fillMaxWidth())
            SecondaryButton("Combine: have both on ${dayInSentence(c.day, today)}", { decide(false) }, Modifier.fillMaxWidth())
            LinkButton("Cancel", { clash = null }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DayCard(
    day: LocalDate,
    today: LocalDate,
    meals: List<MealDto>,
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
                        MealCard(meal)
                    }
                }
            }
        }
    }
}

/** A planned meal's picture and details, in the plan and while it's being dragged. */
@Composable
private fun MealCard(meal: MealDto) {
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
        }
        if (meal.done) Icon(painterResource(Res.drawable.ic_check), "Eaten", Modifier.size(20.dp), tint = colours.primary)
    }
}
