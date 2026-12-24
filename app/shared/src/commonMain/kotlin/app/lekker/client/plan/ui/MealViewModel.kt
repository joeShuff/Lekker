package app.lekker.client.plan.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Photos
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.plan.MealDto
import app.lekker.plan.MealPatch
import io.github.vinceglb.filekit.PlatformFile

/** A planned meal's details as they're being changed. */
class MealViewModel(private val meal: MealDto, private val plan: PlanRepository, stock: StockRepository) : ViewModel() {
    private val stock = if (meal.stockItemId != null) watch(stock.items()) else null

    var day by mutableStateOf(meal.day)
    var slot by mutableStateOf(meal.slot)
    val servings = TextFieldState(meal.servings?.toString().orEmpty())
    val note = TextFieldState(meal.note.orEmpty())

    /** Whether the "How was it?" sheet is open. */
    var describing by mutableStateOf(false)

    /** Whether we're asking if they're sure. */
    var removing by mutableStateOf(false)

    /** The meal once it has been marked as eaten here. "How was it?" comes next, then the leftovers. */
    var eaten by mutableStateOf<MealDto?>(null)
        private set

    val saving = action()

    fun save() = saving.run {
        // Only what's different, so it doesn't undo a change made on another phone.
        val patch = MealPatch(
            date = day.toString().takeIf { it != meal.date },
            slot = slot.takeIf { it != meal.slot },
            servings = servings.string.trim().toIntOrNull().takeIf { it != meal.servings },
            note = note.string.takeIf { it != meal.note.orEmpty() },
        )
        plan.edit(meal, patch)
    }

    fun setEaten(done: Boolean) = saving.run {
        val saved = plan.setDone(meal, done, stock?.value.orEmpty())
        if (saved.done) eaten = saved
    }

    /** A past meal is part of the recipe's history, so removing it removes that too. Ask first. */
    fun askToRemove() {
        if (meal.day < today()) removing = true else remove()
    }

    fun remove() = saving.run { plan.remove(meal) }
}

/** The comment and photos of a meal that's been eaten. */
class MealFeedbackViewModel(private val meal: MealDto, private val plan: PlanRepository, private val photos: Photos) : ViewModel() {
    val comment = TextFieldState(meal.comment.orEmpty())
    var photoIds by mutableStateOf(meal.photoIds)
        private set

    val uploading = action()
    val saving = action()

    fun addPhotos(files: List<PlatformFile>) = uploading.run { files.forEach { photoIds = photoIds + photos.upload(it) } }

    fun removePhoto(id: Long) {
        photoIds = photoIds - id
    }

    fun save() = saving.run {
        val patch = MealPatch(
            comment = comment.string.takeIf { it != meal.comment.orEmpty() },
            photoIds = photoIds.takeIf { it != meal.photoIds },
        )
        plan.edit(meal, patch)
    }
}
