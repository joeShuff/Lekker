package app.lekker.client.plan

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.lekker.client.data.rememberData
import app.lekker.client.shopping.AddToListSheet
import app.lekker.client.shopping.ListLine
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.shortDate
import app.lekker.client.ui.today
import app.lekker.plan.MealDto
import app.lekker.plan.PlannedIngredient
import app.lekker.shopping.ShoppingItemInput
import kotlinx.datetime.LocalDate

const val NOTHING_TO_BUY = "Nothing to buy: no recipes planned, or they're all from the freezer."

/** Shopping for the plan: pick the meals, then the ingredients they need. */
@Composable
fun PlanShopping(from: LocalDate, to: LocalDate, meals: List<MealDto>, onClose: () -> Unit) {
    var skipped by remember { mutableStateOf(emptySet<Long>()) }
    var choosingMeals by remember { mutableStateOf(true) }
    val title = "Shopping for ${shortDate(from)} – ${shortDate(to)}"
    val toShopFor = meals.filter { it.day >= from && it.needsShopping() }
    val picked = toShopFor.filter { it.id !in skipped }

    if (!choosingMeals) {
        val needed = rememberData<List<PlannedIngredient>>(
            "/api/meal-plan/ingredients?from=$from&to=$to&meals=${picked.joinToString(",") { it.id.toString() }}",
            "plan",
        )
        AddToListSheet(title, needed.value?.map(PlannedIngredient::toLine), needed.error, onClose, onBack = { choosingMeals = true })
        return
    }
    Sheet(title, onClose) {
        if (toShopFor.isEmpty()) {
            Text(NOTHING_TO_BUY, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("Untick any meals you've already bought for.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            RowCard(toShopFor, { it.id }) { meal ->
                TickRow(
                    ticked = meal.id !in skipped,
                    meal.title,
                    listOfNotNull(
                        fullDay(meal.day, today()),
                        slotLabel(meal.slot).takeIf { meal.slot != "dinner" },
                        meal.servings?.let { "$it servings" },
                    ).joinToString(" · "),
                    onToggle = { skipped = if (meal.id in skipped) skipped - meal.id else skipped + meal.id },
                )
            }
        }
        PrimaryButton(
            "Next: ingredients for ${picked.size} ${if (picked.size == 1) "meal" else "meals"}",
            { choosingMeals = false },
            Modifier.fillMaxWidth(),
            enabled = picked.isNotEmpty(),
        )
    }
}

private fun PlannedIngredient.toLine() = ListLine(
    key = "$ingredientId-${unit.orEmpty()}",
    label = name,
    detail = "for ${recipes.joinToString(", ")}",
    skipReason = if (inStock) "You have some in stock" else if (optional) "Optional" else null,
    input = ShoppingItemInput(ingredientId = ingredientId, amount = amount, unit = unit, recipeId = recipeIds.firstOrNull()),
)
