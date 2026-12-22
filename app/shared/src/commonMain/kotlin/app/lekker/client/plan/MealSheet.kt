package app.lekker.client.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.offline.DeleteMeal
import app.lekker.client.offline.EditMeal
import app.lekker.client.offline.save
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_message
import app.lekker.client.resources.ic_recipes
import app.lekker.client.stock.AddStockSheet
import app.lekker.client.stock.Cooked
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.PhotoStrip
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.shortDate
import app.lekker.client.ui.theme.link
import app.lekker.client.ui.today
import app.lekker.plan.MealDto
import app.lekker.plan.MealPatch
import app.lekker.stock.StockItemDto
import org.jetbrains.compose.resources.painterResource

private val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

/** A planned meal: change it, mark it eaten, or say how it was. */
@Composable
fun MealSheet(meal: MealDto, onClose: () -> Unit) {
    // After marking it eaten: "How was it?", then the leftovers.
    var after by remember { mutableStateOf<MealDto?>(null) }
    after?.let {
        AfterEating(it, onClose)
        return
    }
    Sheet(meal.title, onClose) { MealForm(meal, onEaten = { after = it }, onClose) }
}

@Composable
private fun MealForm(meal: MealDto, onEaten: (MealDto) -> Unit, onClose: () -> Unit) {
    val lekker = LocalLekker.current
    val action = rememberAction()
    val stock = if (meal.stockItemId != null) rememberData<List<StockItemDto>>("/api/stock", "stock").value.orEmpty() else emptyList()
    var day by remember { mutableStateOf(meal.day) }
    var slot by remember { mutableStateOf(meal.slot) }
    val servings = rememberTextFieldState(meal.servings?.toString().orEmpty())
    val note = rememberTextFieldState(meal.note.orEmpty())
    var describing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    fun remove() = action.run {
        lekker.outbox.save(DeleteMeal(meal))
        onClose()
    }

    val navigator = LocalNavigator.current
    if (meal.recipeId != null) {
        LinkButton("Open recipe", {
            onClose()
            navigator.open(RecipeRoute(meal.recipeId))
        }, icon = Res.drawable.ic_recipes)
    }
    if (meal.stockItemId != null) {
        val portions = meal.servings ?: 1
        Text(
            if (meal.stockGone) "That freezer batch has been used up."
            else "From the freezer: $portions ${if (portions == 1) "portion comes" else "portions come"} out when you mark it eaten.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    DaySlotServings(day, { day = it }, slot, { slot = it }) { modifier ->
        if (meal.recipeId != null) ServingsField(servings, portions = meal.stockItemId != null, modifier)
    }
    Field("Note", note, keyboard = sentences)
    if (meal.isEaten(today())) Feedback(meal, onEdit = { describing = true })
    ErrorText(action.error)
    val toggleEaten: () -> Unit = {
        action.run {
            val change = meal.eaten(!meal.done, stock)
            val saved = lekker.outbox.save(change, likely = change.row)
            if (saved.done) onEaten(saved) else onClose()
        }
    }
    if (meal.done) {
        SecondaryButton("Not eaten yet", toggleEaten, Modifier.fillMaxWidth(), busy = action.busy)
    } else {
        PrimaryButton("Mark as eaten", toggleEaten, Modifier.fillMaxWidth(), busy = action.busy)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // A past meal is part of the recipe's history, so removing it removes that too.
        SecondaryButton("Remove", { if (meal.day < today()) removing = true else remove() }, enabled = !action.busy)
        SecondaryButton(
            "Save changes",
            {
                action.run {
                    // Only what's different, so it doesn't undo a change made on another phone.
                    val patch = MealPatch(
                        date = day.toString().takeIf { it != meal.date },
                        slot = slot.takeIf { it != meal.slot },
                        servings = servings.string.trim().toIntOrNull().takeIf { it != meal.servings },
                        note = note.string.takeIf { it != meal.note.orEmpty() },
                    )
                    lekker.outbox.save(EditMeal(meal, patch))
                    onClose()
                }
            },
            Modifier.weight(1f),
            enabled = !action.busy,
        )
    }
    if (removing) {
        val extras = if (!meal.comment.isNullOrBlank() || meal.photoIds.isNotEmpty()) ", with its comment and photos" else ""
        Confirm(
            "Remove ${meal.title} from ${shortDate(meal.day)}? It counts as eaten, so this also removes it from the recipe's history$extras.",
            "Remove",
            ::remove,
            { removing = false },
        )
    }
    if (describing) MealFeedbackSheet(meal, skip = "Cancel", onClose = { describing = false })
}

/** How a meal was, or a way to say so. */
@Composable
private fun Feedback(meal: MealDto, onEdit: () -> Unit) {
    val comment = meal.comment?.ifBlank { null }
    Surface(onEdit, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(Res.drawable.ic_message), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.link)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (comment != null) Text(comment) else Text("How was it? Add a comment or photo", color = MaterialTheme.colorScheme.link)
                if (meal.photoIds.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        meal.photoIds.take(5).forEach { Photo(it, Modifier.size(48.dp).clip(MaterialTheme.shapes.small), thumbnail = true) }
                    }
                }
            }
        }
    }
}

/** "How was it?": a comment and photos for a meal that's been eaten. */
@Composable
fun MealFeedbackSheet(meal: MealDto, skip: String, onClose: () -> Unit) = Sheet("How was it?", onClose) {
    val lekker = LocalLekker.current
    val save = rememberAction()
    val upload = rememberAction()
    val comment = rememberTextFieldState(meal.comment.orEmpty())
    var photoIds by remember { mutableStateOf(meal.photoIds) }

    Text("${meal.title}. Anything to remember for next time?", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Field("Comment", comment, placeholder = "e.g. Lovely, but halve the chilli", lines = 3, keyboard = sentences)
    PhotoStrip(photoIds, upload, onAdded = { photoIds = photoIds + it }, onRemoved = { photoIds = photoIds - it })
    ErrorText(save.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(skip, onClose, Modifier.weight(1f))
        PrimaryButton(
            "Save",
            {
                save.run {
                    val patch = MealPatch(
                        comment = comment.string.takeIf { it != meal.comment.orEmpty() },
                        photoIds = photoIds.takeIf { it != meal.photoIds },
                    )
                    lekker.outbox.save(EditMeal(meal, patch))
                    onClose()
                }
            },
            Modifier.weight(1f),
            enabled = !upload.busy,
            busy = save.busy,
        )
    }
}

/**
 * What follows marking a meal as eaten: "How was it?", then, for a recipe cooked from scratch, putting the leftovers
 * away. Every step can be skipped.
 */
@Composable
fun AfterEating(meal: MealDto, onClose: () -> Unit) {
    var described by remember { mutableStateOf(false) }
    val recipeId = meal.recipeId.takeIf { meal.stockItemId == null }
    if (!described) {
        MealFeedbackSheet(meal, skip = "Skip", onClose = { if (recipeId != null) described = true else onClose() })
    } else if (recipeId != null) {
        AddStockSheet(onClose, Cooked(recipeId, meal.title, meal.id, coverPhotoId = meal.coverPhotoId))
    }
}
