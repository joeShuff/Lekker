package app.lekker.client.plan.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.domain.features
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.needsShopping
import app.lekker.client.shopping.domain.ListLine
import app.lekker.client.shopping.domain.toLine
import app.lekker.client.shopping.ui.MakeOrBuy
import app.lekker.client.ui.watch
import app.lekker.client.ui.watcher
import app.lekker.plan.MealDto
import app.lekker.plan.PlannedIngredient
import kotlinx.datetime.LocalDateRange

/** Shopping for what's left of the days that are [shown] in the plan: from today, if it's one of them. */
class PlanShoppingViewModel(shown: LocalDateRange, private val plan: PlanRepository, session: Session) : ViewModel() {
    val days: LocalDateRange = today().let { today -> (if (today in shown) today else shown.start)..shown.endInclusive }

    private val planned = watch(plan.meals(shown))
    val meals: List<MealDto> get() = planned.value.orEmpty().filter { it.day in days && it.needsShopping() }

    private var skipped by mutableStateOf(emptySet<Long>())
    val picked: List<MealDto> get() = meals.filter { it.id !in skipped }

    fun toggle(meal: MealDto) {
        skipped = if (meal.id in skipped) skipped - meal.id else skipped + meal.id
    }

    private val checkStock = session.features.freezer
    private val needed = watcher<List<PlannedIngredient>>()

    /** What the picked meals need. Null while they're still being picked. */
    var toBuy by mutableStateOf<MakeOrBuy?>(null)
        private set

    /** What to buy. Null while it's worked out. */
    val lines: List<ListLine>? get() = toBuy?.ingredients?.map { it.toLine("for ${it.recipes.joinToString(", ")}", checkStock) }

    fun showIngredients() {
        val meals = picked
        toBuy = MakeOrBuy(needed) { making -> plan.ingredients(days, meals, making) }
    }

    fun backToMeals() {
        toBuy = null
        needed.watch(null)
    }
}
