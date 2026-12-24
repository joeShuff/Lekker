package app.lekker.client.recipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.data.ApiException
import app.lekker.client.data.watch
import app.lekker.client.plan.PlanRepository
import app.lekker.client.plan.day
import app.lekker.client.plan.needsShopping
import app.lekker.client.shopping.ListLine
import app.lekker.client.stock.StockRepository
import app.lekker.client.timers.Duration
import app.lekker.client.timers.Timers
import app.lekker.client.ui.action
import app.lekker.client.ui.today
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.shopping.ShoppingItemInput
import app.lekker.stock.StockItemDto
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.exceptions.FileKitException
import io.github.vinceglb.filekit.write
import kotlinx.io.IOException

/** The sheets a recipe's buttons open. */
enum class RecipeSheet { List, Plan, Freezer, Share }

/** A recipe to cook from, and what can be done with it. */
class RecipeViewModel(
    private val id: Long,
    private val recipes: RecipeRepository,
    private val plan: PlanRepository,
    stock: StockRepository,
    private val timers: Timers,
    saved: SavedStateHandle,
) : ViewModel() {
    private val fetched = watch(recipes.one(id))
    private val fetchedHistory = watch(plan.history(id))
    private val planned = watch(plan.meals(today()..today()))
    private val fetchedStock = watch(stock.items())

    /** Null until it has loaded. */
    val recipe: RecipeDetail? get() = fetched.value
    val error: String? get() = removing.error ?: fetched.error

    /** Each time it was eaten, newest first. */
    val history: List<MealDto> get() = fetchedHistory.value.orEmpty()

    /** What's left of it in the freezer or fridge. */
    val inStock: List<StockItemDto> get() = fetchedStock.value.orEmpty().filter { it.recipeId == id }

    private var chosenServings by saved.saveable { mutableStateOf(0) }

    /** How many it's being cooked for. */
    val servings: Int get() = if (chosenServings > 0) chosenServings else recipe?.servings ?: 1
    val scale: Double get() = recipe?.let { servings.toDouble() / it.servings } ?: 1.0

    fun changeServings(number: Int) {
        chosenServings = number
    }

    /** The ingredients that have been ticked off, and the steps that are done, while the page is open. */
    var have by saved.saveable { mutableStateOf(emptyList<Long>()) }
        private set
    var done by saved.saveable { mutableStateOf(emptyList<Long>()) }
        private set

    fun toggleIngredient(id: Long) {
        have = have.toggled(id)
    }

    fun toggleStep(id: Long) {
        done = done.toggled(id)
    }

    /** A step's number and its time to choose from, like "10 to 15 minutes". */
    var timing by mutableStateOf<Pair<Int, Duration>?>(null)

    fun startTimer(step: Int, seconds: Int) {
        val recipe = recipe ?: return
        timers.start(id, recipe.name, step, stepSummary(recipe.steps[step - 1].text, recipe.ingredients), seconds)
    }

    /** Which sheet is open. */
    var sheet by mutableStateOf<RecipeSheet?>(null)

    /** The meal that was just made, to ask how it was and put the leftovers away. */
    var eaten by mutableStateOf<MealDto?>(null)
    val making = action()

    /** Ticks off today's plan if it's on there, otherwise adds it to today as already eaten. */
    fun madeIt() = making.run {
        val recipe = recipe ?: return@run
        val meal = planned.value?.find { it.recipeId == id && it.day == today() && it.needsShopping() }
        eaten = if (meal != null) {
            plan.setDone(meal, true)
        } else {
            plan.add(MealInput(today().toString(), recipeId = id, servings = servings, done = true), recipe.name, recipe.photoIds.firstOrNull())
        }
    }

    private var pdf: ByteArray? = null
    val savingPdf = action()

    /** Has the server make a PDF for the servings picked, then has [choosePlace] ask where to keep it. */
    fun downloadPdf(choosePlace: (fileName: String) -> Unit) = savingPdf.run {
        val recipe = recipe ?: return@run
        pdf = recipes.pdf(id, servings)
        choosePlace(fileName(recipe.name))
    }

    fun savePdf(file: PlatformFile) = savingPdf.run {
        // Android can close the app while you choose a place, and what was downloaded goes with it.
        val bytes = pdf ?: recipes.pdf(id, servings)
        try {
            file.write(bytes)
        } catch (_: FileKitException) {
            throw ApiException("Couldn't save the PDF there")
        } catch (_: IOException) {
            throw ApiException("Couldn't save the PDF there")
        }
    }

    /** The past meal whose comment and photos are being changed. */
    var describing by mutableStateOf<MealDto?>(null)

    /** The photo of a past meal that's filling the screen. */
    var openPhoto by mutableStateOf<Long?>(null)

    /** Whether we're asking if they're sure. */
    var askingToRemove by mutableStateOf(false)
    val removing = action()

    fun remove() {
        askingToRemove = false
        removing.run { recipes.remove(id) }
    }
}

/** [name] without what phones and computers don't allow in the name of a file. */
internal fun fileName(name: String) = name.map { if (it in "/\\:*?\"<>|" || it.isISOControl()) ' ' else it }
    .joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ").trim('.', ' ').ifEmpty { "Recipe" }

private fun List<Long>.toggled(id: Long) = if (id in this) this - id else this + id

/** Its ingredients to buy, scaled to [servings]. */
fun RecipeDetail.listLines(servings: Int) = ingredients.map { line ->
    ListLine(
        key = line.id.toString(),
        label = line.name,
        detail = line.note,
        skipReason = if (line.optional) "Optional" else null,
        input = ShoppingItemInput(
            ingredientId = line.ingredientId,
            amount = line.amount?.let { it * servings / this.servings },
            unit = line.unit,
            recipeId = id,
        ),
    )
}

fun RecipeDetail.summary() = RecipeSummary(id, name, description, photoIds.firstOrNull(), servings, totalMinutes, tags, updatedAt)
