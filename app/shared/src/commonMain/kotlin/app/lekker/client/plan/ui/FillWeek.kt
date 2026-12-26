package app.lekker.client.plan.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.formatMinutes
import app.lekker.client.plan.domain.fullDay
import app.lekker.client.plan.domain.label
import app.lekker.client.plan.domain.reasonText
import app.lekker.client.recipes.ui.Fact
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_clock
import app.lekker.client.resources.ic_close
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_lock
import app.lekker.client.resources.ic_lock_open
import app.lekker.client.resources.ic_refresh
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.theme.link
import app.lekker.plan.NightKind
import app.lekker.plan.SuggestedMeal
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** In the order they're offered. */
private val nightKinds = listOf(NightKind.NORMAL, NightKind.QUICK, NightKind.FREE, NightKind.VISITORS, NightKind.OUT)

/** Suggests a dinner for each empty night: say what the nights are like, then keep, swap or drop what comes up. */
@Composable
fun FillWeekSheet(days: LocalDateRange, onClose: () -> Unit) = Sheet("Fill my week", onClose, tall = true) {
    val viewModel = koinViewModel<FillWeekViewModel> { parametersOf(days) }
    WhenDone(viewModel.adding, onClose)
    val nights = viewModel.nights
    when {
        nights == null -> CircularProgressIndicator()
        nights.isEmpty() -> Text("Every night here already has a dinner.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        viewModel.choosingNights -> ChooseNights(viewModel, nights)
        else -> Suggestions(viewModel, nights)
    }
}

@Composable
private fun Faint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A card for each night, filling what's left of the sheet. */
@Composable
private fun ColumnScope.Nights(nights: List<LocalDate>, viewModel: FillWeekViewModel, content: @Composable ColumnScope.(LocalDate) -> Unit) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        nights.forEach { night ->
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    val kind = viewModel.kind(night)
                    val said = if (viewModel.choosingNights || kind == NightKind.NORMAL) "" else " · ${kind.label}"
                    Text(fullDay(night, viewModel.today) + said, style = MaterialTheme.typography.titleSmall)
                    content(night)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ChooseNights(viewModel: FillWeekViewModel, nights: List<LocalDate>) {
    val freezer = LocalHousehold.current.features.freezer
    Text(
        "What sort of night is each one? Quick nights get something fast${if (freezer) " or from the freezer" else ""}. Free nights get a bigger cook.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Nights(nights, viewModel) { night ->
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            nightKinds.forEach { kind -> FilterChip(viewModel.kind(night) == kind, { viewModel.setKind(night, kind) }, { Text(kind.label) }) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        fun favourites(number: Int) = if (number == 0) "None" else "$number"
        PickerField("Old favourites", favourites(viewModel.favourites), (0..3).toList(), ::favourites, viewModel::chooseFavourites, Modifier.weight(1f))
        if (freezer) PickerField("Freezer portions", "${viewModel.portions}", (1..6).toList(), { "$it" }, viewModel::choosePortions, Modifier.weight(1f))
    }
    ErrorText(viewModel.suggesting.error)
    PrimaryButton("Suggest dinners", viewModel::suggest, Modifier.fillMaxWidth(), enabled = viewModel.open.isNotEmpty(), busy = viewModel.suggesting.busy)
}

@Composable
private fun ColumnScope.Suggestions(viewModel: FillWeekViewModel, nights: List<LocalDate>) {
    val busy = viewModel.suggesting.busy
    Nights(nights, viewModel) { night ->
        val meal = viewModel.suggestion(night)
        if (meal != null) {
            Suggestion(viewModel, night, meal)
        } else {
            val removed = night in viewModel.removed
            Row(verticalAlignment = Alignment.CenterVertically) {
                Faint(if (viewModel.kind(night) == NightKind.OUT) "Eating out" else if (removed) "Left empty" else "Nothing left that fits this night", Modifier.weight(1f))
                if (removed) LinkButton("Undo", { viewModel.undoRemove(night) })
            }
        }
    }
    ErrorText(viewModel.suggesting.error ?: viewModel.adding.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Change nights", viewModel::changeNights, Modifier.weight(1f))
        SecondaryButton("Try again", viewModel::tryAgain, Modifier.weight(1f), enabled = viewModel.canTryAgain, busy = busy)
    }
    val count = viewModel.chosen.size
    PrimaryButton(
        "Add $count ${if (count == 1) "dinner" else "dinners"} to the plan",
        viewModel::accept,
        Modifier.fillMaxWidth(),
        enabled = count > 0 && !busy,
        busy = viewModel.adding.busy,
    )
}

@Composable
private fun Suggestion(viewModel: FillWeekViewModel, night: LocalDate, meal: SuggestedMeal) {
    val locked = night in viewModel.locked
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Photo(meal.coverPhotoId, Modifier.size(56.dp).clip(MaterialTheme.shapes.medium), thumbnail = true)
        Column(Modifier.weight(1f)) {
            Text(meal.title)
            Faint(reasonText(meal, viewModel.today))
            val time = formatMinutes(meal.totalMinutes)
            if (meal.stockItemId != null) {
                Fact(Res.drawable.ic_freezer, "${meal.servings} ${if (meal.servings == 1) "portion" else "portions"}")
            } else if (time.isNotEmpty()) {
                Fact(Res.drawable.ic_clock, time + if (meal.slowCooked) ", start it earlier in the day" else "")
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        viewModel.servingsBox(night)?.let { Field("Servings", it, Modifier.width(112.dp), keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)) }
        Spacer(Modifier.weight(1f))
        if (!locked) LinkButton("Swap", { if (!viewModel.suggesting.busy) viewModel.swap(meal) }, icon = Res.drawable.ic_refresh)
        IconButton({ viewModel.toggleLock(night) }) {
            Icon(
                painterResource(if (locked) Res.drawable.ic_lock else Res.drawable.ic_lock_open),
                if (locked) "Unlock ${meal.title}" else "Lock ${meal.title}",
                Modifier.size(18.dp),
                tint = if (locked) MaterialTheme.colorScheme.link else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton({ viewModel.remove(night) }) { Icon(painterResource(Res.drawable.ic_close), "Remove ${meal.title}", Modifier.size(18.dp)) }
    }
}
