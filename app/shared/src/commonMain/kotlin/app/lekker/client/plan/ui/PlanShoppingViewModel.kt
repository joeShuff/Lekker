package app.lekker.client.plan.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.needsShopping
import app.lekker.client.shopping.domain.ListLine
import app.lekker.client.ui.watch
import app.lekker.client.ui.watcher
import app.lekker.plan.MealDto
import app.lekker.plan.PlannedIngredient
import app.lekker.shopping.ShoppingItemInput
import kotlinx.datetime.LocalDateRange

/** Shopping for what's left of the days that are [shown] in the plan: from today, if it's one of them. */
class PlanShoppingViewModel(shown: LocalDateRange, private val plan: PlanRepository) : ViewModel() {
    val days: LocalDateRange = today().let { today -> (if (today in shown) today else shown.start)..shown.endInclusive }

    private val planned = watch(plan.meals(shown))
    val meals: List<MealDto> get() = planned.value.orEmpty().filter { it.day in days && it.needsShopping() }

    private var skipped by mutableStateOf(emptySet<Long>())
    val picked: List<MealDto> get() = meals.filter { it.id !in skipped }

    fun toggle(meal: MealDto) {
        skipped = if (meal.id in skipped) skipped - meal.id else skipped + meal.id
    }

    private val needed = watcher<List<PlannedIngredient>>()

    /** False once the meals are picked, and it's on to their ingredients. */
    val choosingMeals: Boolean get() = needed.current == null

    /** What to buy. Null while it's worked out. */
    val lines: List<ListLine>? get() = needed.current?.value?.map(PlannedIngredient::toLine)
    val error: String? get() = needed.current?.error

    fun showIngredients() = needed.watch(plan.ingredients(days, picked))

    fun backToMeals() = needed.watch(null)
}

private fun PlannedIngredient.toLine() = ListLine(
    key = "$ingredientId-${unit.orEmpty()}",
    label = name,
    detail = "for ${recipes.joinToString(", ")}",
    skipReason = if (inStock) "You have some in stock" else if (optional) "Optional" else null,
    input = ShoppingItemInput(ingredientId = ingredientId, amount = amount, unit = unit, recipeId = recipeIds.firstOrNull()),
)
