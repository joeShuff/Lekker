package app.lekker.client.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.offline.AddMeal
import app.lekker.client.offline.save
import app.lekker.client.plan.AddMealSheet
import app.lekker.client.plan.AfterEating
import app.lekker.client.plan.eaten
import app.lekker.client.plan.needsShopping
import app.lekker.client.plan.toMeal
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_calendar_plus
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_shopping
import app.lekker.client.shopping.AddToListSheet
import app.lekker.client.shopping.ListLine
import app.lekker.client.stock.AddStockSheet
import app.lekker.client.stock.Cooked
import app.lekker.client.ui.FreezerRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.today
import app.lekker.client.units.formatNumber
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.shopping.ShoppingItemInput
import app.lekker.stock.StockItemDto

private enum class Open { List, Plan, Freezer }

/** What you can do with a recipe, for the number of [servings] picked on its page. */
@Composable
fun RecipeActions(recipe: RecipeDetail, servings: Int) {
    val lekker = LocalLekker.current
    val navigator = LocalNavigator.current
    val today = today().toString()
    val planned = rememberData<List<MealDto>>("/api/meal-plan?from=$today&to=$today", "plan").value
    val stock = rememberData<List<StockItemDto>>("/api/stock", "stock").value.orEmpty().filter { it.recipeId == recipe.id }
    val madeIt = rememberAction()
    val pdf = rememberAction()
    var open by remember { mutableStateOf<Open?>(null) }
    var eaten by remember { mutableStateOf<MealDto?>(null) }
    val close = { open = null }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SecondaryButton("Add to list", { open = Open.List }, icon = Res.drawable.ic_shopping)
            SecondaryButton("Plan", { open = Open.Plan }, icon = Res.drawable.ic_calendar_plus)
            SecondaryButton(
                "Made it today",
                {
                    madeIt.run {
                        // Ticks off today's plan if it's on there, otherwise adds it to today as already eaten.
                        val meal = planned?.find { it.recipeId == recipe.id && it.needsShopping() }
                        eaten = if (meal != null) {
                            val change = meal.eaten(true)
                            lekker.outbox.save(change, likely = change.row)
                        } else {
                            val input = MealInput(today, recipeId = recipe.id, servings = servings, done = true)
                            val row = input.toMeal(recipe.name, recipe.photoIds.firstOrNull())
                            lekker.outbox.save(AddMeal(input, row), likely = row)
                        }
                    }
                },
                busy = madeIt.busy,
                icon = Res.drawable.ic_chef_hat,
            )
            SecondaryButton("Put away", { open = Open.Freezer }, icon = Res.drawable.ic_freezer)
            DownloadPdfButton(recipe, servings, pdf)
        }
        if (stock.isNotEmpty()) {
            val portions = stock.filter { it.unit == null }.sumOf { it.quantity }
            LinkButton(
                "${formatNumber(portions, useFractions = true)} in the ${stock[0].locationName.lowercase()}",
                { navigator.open(FreezerRoute) },
                icon = Res.drawable.ic_freezer,
            )
        }
        ErrorText(madeIt.error ?: pdf.error)
    }

    when (open) {
        Open.List -> AddToListSheet("${recipe.name} for $servings", recipe.listLines(servings), error = null, close)
        Open.Plan -> AddMealSheet(close, recipe = recipe.summary(), servings = servings)
        Open.Freezer -> AddStockSheet(close, Cooked(recipe.id, recipe.name, portions = (servings - 2).coerceAtLeast(1), coverPhotoId = recipe.photoIds.firstOrNull()))
        null -> {}
    }
    eaten?.let { AfterEating(it) { eaten = null } }
}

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

private fun RecipeDetail.summary() = RecipeSummary(id, name, description, photoIds.firstOrNull(), servings, totalMinutes, tags, updatedAt)
