package app.lekker.client.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalHousehold
import app.lekker.client.plan.MealFeedbackSheet
import app.lekker.client.plan.day
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_message
import app.lekker.client.stock.quantityLabel
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.PhotoViewer
import app.lekker.client.ui.historyDate
import app.lekker.plan.MealDto

private const val FEW = 5

/** Each time the recipe was eaten, newest first, with how it went. */
@Composable
fun RecipeHistory(meals: List<MealDto>) {
    var all by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MealDto?>(null) }
    var photo by remember { mutableStateOf<Long?>(null) }
    val shown = if (all) meals else meals.take(FEW)
    Panel {
        Heading("History")
        shown.forEachIndexed { index, meal ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            HistoryEntry(meal, onEdit = { editing = meal }, onPhoto = { photo = it })
        }
        if (meals.size > shown.size) LinkButton("Show all ${meals.size}", { all = true })
    }
    editing?.let { MealFeedbackSheet(it, skip = "Cancel") { editing = null } }
    photo?.let { PhotoViewer(it) { photo = null } }
}

@Composable
private fun HistoryEntry(meal: MealDto, onEdit: () -> Unit, onPhoto: (Long) -> Unit) {
    val comment = meal.comment?.ifBlank { null }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(historyDate(meal.day), style = MaterialTheme.typography.titleSmall)
                val details = listOfNotNull(
                    "from the freezer".takeIf { meal.stockItemId != null },
                    meal.leftovers?.let { "${quantityLabel(it, meal.leftoversUnit, LocalHousehold.current.unitSystem)} put away" },
                )
                if (details.isNotEmpty()) {
                    Text(
                        details.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LinkButton(if (comment != null || meal.photoIds.isNotEmpty()) "Edit" else "Add comment", onEdit, icon = Res.drawable.ic_message)
        }
        if (comment != null) Text(comment)
        if (meal.photoIds.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                meal.photoIds.forEach { id ->
                    Photo(
                        id,
                        Modifier.size(80.dp).clip(MaterialTheme.shapes.medium).clickable(onClickLabel = "Open") { onPhoto(id) },
                        thumbnail = true,
                        description = "Photo of the meal",
                    )
                }
            }
        }
    }
}
