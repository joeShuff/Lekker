package app.lekker.client.plan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.isEaten
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_message
import app.lekker.client.resources.ic_recipes
import app.lekker.client.stock.ui.AddStockSheet
import app.lekker.client.stock.ui.Cooked
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.OwnViewModels
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.PhotoStrip
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.theme.link
import app.lekker.plan.MealDto
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

/** A planned meal: change it, mark it eaten, or say how it was. */
@Composable
fun MealSheet(meal: MealDto, onClose: () -> Unit) = OwnViewModels {
    val viewModel = koinViewModel<MealViewModel> { parametersOf(meal) }
    val eaten = viewModel.eaten
    if (eaten != null) {
        AfterEating(eaten, onClose)
    } else {
        WhenDone(viewModel.saving, onClose)
        Sheet(meal.title, onClose) { MealForm(meal, viewModel, onClose) }
    }
}

@Composable
private fun MealForm(meal: MealDto, viewModel: MealViewModel, onClose: () -> Unit) {
    val navigator = LocalNavigator.current
    if (meal.recipeId != null) {
        LinkButton("Open recipe", {
            onClose()
            navigator.open(RecipeRoute(meal.recipeId, servings = meal.servings ?: 0))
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
    DaySlotServings(viewModel.day, { viewModel.day = it }, viewModel.slot, { viewModel.slot = it }) { modifier ->
        if (meal.recipeId != null) ServingsField(viewModel.servings, portions = meal.stockItemId != null, modifier)
    }
    Field("Note", viewModel.note, keyboard = sentences)
    if (meal.isEaten(today())) Feedback(meal, onEdit = { viewModel.describing = true })
    ErrorText(viewModel.saving.error)
    if (meal.done) {
        SecondaryButton("Not eaten yet", { viewModel.setEaten(false) }, Modifier.fillMaxWidth(), busy = viewModel.saving.busy)
    } else {
        PrimaryButton("Mark as eaten", { viewModel.setEaten(true) }, Modifier.fillMaxWidth(), busy = viewModel.saving.busy)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton("Remove", viewModel::askToRemove, enabled = !viewModel.saving.busy)
        SecondaryButton("Save changes", viewModel::save, Modifier.weight(1f), enabled = !viewModel.saving.busy)
    }
    if (viewModel.removing) {
        val extras = if (!meal.comment.isNullOrBlank() || meal.photoIds.isNotEmpty()) ", with its comment and photos" else ""
        Confirm(
            "Remove ${meal.title} from ${shortDate(meal.day)}? It counts as eaten, so this also removes it from the recipe's history$extras.",
            "Remove",
            viewModel::remove,
            { viewModel.removing = false },
        )
    }
    if (viewModel.describing) MealFeedbackSheet(meal, skip = "Cancel", onClose = { viewModel.describing = false })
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
    val viewModel = koinViewModel<MealFeedbackViewModel> { parametersOf(meal) }
    WhenDone(viewModel.saving, onClose)

    Text("${meal.title}. Anything to remember for next time?", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Field("Comment", viewModel.comment, placeholder = "e.g. Lovely, but halve the chilli", lines = 3, keyboard = sentences)
    PhotoStrip(viewModel.photoIds, viewModel.uploading, viewModel::addPhotos, viewModel::removePhoto)
    ErrorText(viewModel.saving.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(skip, onClose, Modifier.weight(1f))
        PrimaryButton("Save", viewModel::save, Modifier.weight(1f), enabled = !viewModel.uploading.busy, busy = viewModel.saving.busy)
    }
}

/**
 * What follows marking a meal as eaten: "How was it?", then, for a recipe cooked from scratch, putting the leftovers
 * away if the household uses the freezer. Every step can be skipped.
 */
@Composable
fun AfterEating(meal: MealDto, onClose: () -> Unit) {
    var described by rememberSaveable { mutableStateOf(false) }
    val recipeId = meal.recipeId.takeIf { meal.stockItemId == null && LocalHousehold.current.features.freezer }
    if (!described) {
        MealFeedbackSheet(meal, skip = "Skip", onClose = { if (recipeId != null) described = true else onClose() })
    } else if (recipeId != null) {
        AddStockSheet(onClose, Cooked(recipeId, meal.title, meal.id, coverPhotoId = meal.coverPhotoId))
    }
}
