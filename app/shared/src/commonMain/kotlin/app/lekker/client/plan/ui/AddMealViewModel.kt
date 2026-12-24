package app.lekker.client.plan.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.plan.MealInput
import app.lekker.recipes.RecipeSummary
import app.lekker.stock.StockItemDto
import kotlinx.datetime.LocalDate

/** What we already know about a meal to plan, for so many [servings]. With a recipe or something from the freezer, there's nothing to pick. */
class NewMeal(
    val day: LocalDate = today(),
    val recipe: RecipeSummary? = null,
    val servings: Int? = recipe?.servings,
    val stockItem: StockItemDto? = null,
) {
    val name: String? get() = recipe?.name ?: stockItem?.name
}

/** Where a meal comes from. */
enum class MealSource(val label: String) { Recipe("Recipe"), Freezer("Freezer"), Other("Other") }

class AddMealViewModel(new: NewMeal, private val plan: PlanRepository, stock: StockRepository) : ViewModel() {
    private val fetchedStock = watch(stock.items())

    /** What could be planned from the freezer. Null while it loads. */
    val stock: List<StockItemDto>? get() = fetchedStock.value?.filter { it.unit == null }
    val stockError: String? get() = fetchedStock.error

    var source by mutableStateOf(if (new.stockItem != null) MealSource.Freezer else MealSource.Recipe)
        private set
    var recipe by mutableStateOf(new.recipe)
        private set
    var stockItem by mutableStateOf(new.stockItem)
        private set

    /** Pick first. The day, meal and servings follow once something is chosen. */
    val chosen: Boolean get() = isOther || recipe != null || stockItem != null
    val isOther: Boolean get() = source == MealSource.Other

    var day by mutableStateOf(new.day)
    var slot by mutableStateOf("dinner")
    val title = TextFieldState()
    val servings = TextFieldState(if (new.stockItem != null) "2" else new.servings?.toString().orEmpty())
    private val servingsNumber: Int? get() = servings.string.trim().toIntOrNull()

    /** Whether the shopping will be for more or less than the recipe makes. */
    val scaled: Boolean get() = recipe?.servings?.let { usual -> servingsNumber?.let { it != usual } } ?: false

    fun chooseSource(source: MealSource) {
        this.source = source
        unchoose()
    }

    fun choose(recipe: RecipeSummary) {
        this.recipe = recipe
        servings.setTextAndPlaceCursorAtEnd(recipe.servings.toString())
    }

    fun choose(item: StockItemDto) {
        stockItem = item
        servings.setTextAndPlaceCursorAtEnd("2")
    }

    /** Goes back to picking. */
    fun unchoose() {
        recipe = null
        stockItem = null
    }

    val adding = action()
    val ready: Boolean get() = !isOther || title.text.isNotBlank()

    fun add() = adding.run {
        val input = MealInput(
            date = day.toString(),
            slot = slot,
            title = title.string.takeIf { isOther },
            recipeId = recipe?.id,
            stockItemId = stockItem?.id,
            servings = servingsNumber.takeIf { !isOther },
        )
        val name = recipe?.name ?: stockItem?.name ?: title.string.trim()
        plan.add(input, name, recipe?.coverPhotoId ?: stockItem?.recipeCoverPhotoId, recipe?.id ?: stockItem?.recipeId)
    }
}
