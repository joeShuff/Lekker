package app.lekker.client.plan.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.day
import app.lekker.client.plan.domain.fullDay
import app.lekker.client.plan.domain.slotLabel
import app.lekker.client.shopping.ui.AddToListSheet
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.OwnViewModels
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import kotlinx.datetime.LocalDateRange
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** For when nothing planned needs shopping. */
@Composable
fun NothingToBuy() = Text(
    "Nothing to buy: no recipes planned${if (LocalHousehold.current.features.freezer) ", or they're all from the freezer" else ""}.",
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Shopping for the plan: pick the meals, then the ingredients they need. */
@Composable
fun PlanShopping(shown: LocalDateRange, onClose: () -> Unit) = OwnViewModels {
    val viewModel = koinViewModel<PlanShoppingViewModel> { parametersOf(shown) }
    val title = "Shopping for ${shortDate(viewModel.days.start)} – ${shortDate(viewModel.days.endInclusive)}"
    val toBuy = viewModel.toBuy
    if (toBuy == null) {
        ChooseMeals(title, viewModel, onClose)
    } else {
        AddToListSheet(title, toBuy, viewModel.lines, onClose, onBack = viewModel::backToMeals)
    }
}

@Composable
private fun ChooseMeals(title: String, viewModel: PlanShoppingViewModel, onClose: () -> Unit) {
    val picked = viewModel.picked
    Sheet(title, onClose) {
        if (viewModel.meals.isEmpty()) {
            NothingToBuy()
        } else {
            Text("Untick any meals you've already bought for.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            RowCard(viewModel.meals, { it.id }) { meal ->
                TickRow(
                    ticked = meal in picked,
                    meal.title,
                    listOfNotNull(
                        fullDay(meal.day, today()),
                        slotLabel(meal.slot).takeIf { meal.slot != "dinner" },
                        meal.servings?.let { "$it servings" },
                    ).joinToString(" · "),
                    onToggle = { viewModel.toggle(meal) },
                )
            }
        }
        PrimaryButton(
            "Next: ingredients for ${picked.size} ${if (picked.size == 1) "meal" else "meals"}",
            viewModel::showIngredients,
            Modifier.fillMaxWidth(),
            enabled = picked.isNotEmpty(),
        )
    }
}
