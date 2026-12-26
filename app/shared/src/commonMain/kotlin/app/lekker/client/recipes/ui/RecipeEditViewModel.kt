package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.domain.Photos
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.recipes.RecipeSummary
import io.github.vinceglb.filekit.PlatformFile
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Writes a new recipe, or changes the one with this [id]. An id of 0 is for a new one. */
class RecipeEditViewModel(
    val id: Long,
    private val recipes: RecipeRepository,
    private val ingredients: IngredientRepository,
    private val photos: Photos,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val isNew = id == 0L

    /** Null while the recipe loads. */
    var editor by mutableStateOf(if (isNew) RecipeEditor(null, saved) else null)
        private set
    var loadingError by mutableStateOf<String?>(null)
        private set

    init {
        if (!isNew) viewModelScope.launch { load() }
    }

    /**
     * Only once: changes made elsewhere mustn't undo the ones being made here.
     * Saving replaces the whole recipe, so it never starts from an old one: that would undo what others changed since.
     */
    private suspend fun load() {
        val fetched = recipes.one(id)
        while (true) {
            fetched.value?.takeUnless { fetched.isOld }?.let {
                editor = RecipeEditor(it, saved)
                return
            }
            fetched.refresh()
            if (fetched.value == null || fetched.isOld) {
                loadingError = fetched.error ?: "Changing a recipe needs a connection."
                delay(3.seconds)
            }
        }
    }

    // Photos

    val uploading = action()

    fun addPhotos(files: List<PlatformFile>) = uploading.run { files.forEach { file -> photos.upload(file).let { editor?.addPhoto(it) } } }

    fun setStepPhoto(key: Int, files: List<PlatformFile>) = uploading.run {
        val photo = photos.upload(files.last())
        editor?.changeStep(key) { it.copy(photoId = photo) }
    }

    // Ingredients

    private val fetchedLibrary = watch(ingredients.all())
    private val library get() = fetchedLibrary.value.orEmpty()

    fun typeIngredient(key: Int, name: String, amount: String, note: String, section: String) {
        editor?.typeIngredient(key, name, amount, note, section, library)
    }

    val knownNames: List<String> get() = library.map { it.name }

    /** Whether the open ingredient is getting a recipe to be made from. */
    var pickingRecipe by mutableStateOf(false)

    fun makeFrom(recipe: RecipeSummary) {
        editor?.makeFrom(recipe)
        pickingRecipe = false
    }

    /** Whether the sheet for a copied list is open. */
    var pasting by mutableStateOf(false)
        private set
    val pasted = TextFieldState()
    val parsing = action()

    fun startPasting() {
        pasted.clearText()
        parsing.clearError()
        pasting = true
    }

    fun stopPasting() {
        pasting = false
    }

    fun addPasted() = parsing.run {
        editor?.addPasted(ingredients.parse(pasted.string.lines()))
        pasting = false
    }

    // Saving and leaving

    val saving = action()
    val ready: Boolean get() = editor?.name?.text?.isNotBlank() == true && !uploading.busy

    /** The recipe's id, once it's saved. */
    var savedId by mutableStateOf<Long?>(null)
        private set

    fun save() = saving.run {
        editor?.let { savedId = recipes.save(id.takeIf { !isNew }, it.toInput()).id }
    }

    /** Whether we're asking if they're sure. */
    var askingToLeave by mutableStateOf(false)

    /** Returns whether it's fine to leave now. If not, it asks first. */
    fun leave(): Boolean {
        askingToLeave = editor?.changed == true
        return !askingToLeave
    }
}
