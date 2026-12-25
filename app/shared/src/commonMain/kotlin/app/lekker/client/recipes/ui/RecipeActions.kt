package app.lekker.client.recipes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.today
import app.lekker.client.plan.ui.AddMealSheet
import app.lekker.client.plan.ui.AfterEating
import app.lekker.client.plan.ui.NewMeal
import app.lekker.client.recipes.domain.summary
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_calendar_plus
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.resources.ic_download
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_shopping
import app.lekker.client.shopping.ui.AddToListSheet
import app.lekker.client.stock.ui.AddStockSheet
import app.lekker.client.stock.ui.Cooked
import app.lekker.client.ui.FreezerRoute
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.OwnViewModels
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.units.domain.formatNumber
import app.lekker.recipes.RecipeDetail
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** What you can do with a recipe, for the number of [servings] picked on its page. */
@Composable
fun RecipeActions(recipe: RecipeDetail, viewModel: RecipeViewModel) {
    val navigator = LocalNavigator.current
    val servings = viewModel.servings
    val features = LocalHousehold.current.features
    val stock = if (features.freezer) viewModel.inStock else emptyList()
    val savePdf = rememberFileSaverLauncher(FileKitDialogSettings.createDefault()) { file -> file?.let(viewModel::savePdf) }
    val close = { viewModel.sheet = null }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (features.shopping) SecondaryButton("Add to list", { viewModel.sheet = RecipeSheet.List }, icon = Res.drawable.ic_shopping)
            if (features.plan) SecondaryButton("Plan", { viewModel.sheet = RecipeSheet.Plan }, icon = Res.drawable.ic_calendar_plus)
            SecondaryButton("Made it today", viewModel::madeIt, busy = viewModel.making.busy, icon = Res.drawable.ic_chef_hat)
            if (features.freezer) SecondaryButton("Put away", { viewModel.sheet = RecipeSheet.Freezer }, icon = Res.drawable.ic_freezer)
            SecondaryButton(
                "Download PDF",
                { viewModel.downloadPdf { savePdf.launch(it, defaultExtension = "pdf") } },
                busy = viewModel.savingPdf.busy,
                icon = Res.drawable.ic_download,
            )
        }
        if (stock.isNotEmpty()) {
            val portions = stock.filter { it.unit == null }.sumOf { it.quantity }
            LinkButton(
                "${formatNumber(portions, useFractions = true)} in the ${stock[0].locationName.lowercase()}",
                { navigator.open(FreezerRoute) },
                icon = Res.drawable.ic_freezer,
            )
        }
        ErrorText(viewModel.making.error ?: viewModel.savingPdf.error)
    }

    when (viewModel.sheet) {
        RecipeSheet.List -> RecipeShopping(recipe, servings, close)
        RecipeSheet.Plan -> AddMealSheet(close, NewMeal(recipe = recipe.summary(), servings = servings))
        RecipeSheet.Freezer -> AddStockSheet(close, Cooked(recipe.id, recipe.name, portions = (servings - 2).coerceAtLeast(1), coverPhotoId = recipe.photoIds.firstOrNull()))
        RecipeSheet.Share -> ShareRecipeSheet(recipe.id, close)
        null -> {}
    }
    viewModel.eaten?.let { AfterEating(it) { viewModel.eaten = null } }
}

/** Shopping for a recipe: pick the ingredients to buy, or to make. */
@Composable
private fun RecipeShopping(recipe: RecipeDetail, servings: Int, onClose: () -> Unit) = OwnViewModels {
    val viewModel = koinViewModel<RecipeShoppingViewModel> { parametersOf(recipe, servings) }
    AddToListSheet("${recipe.name} for $servings", viewModel.toBuy, viewModel.lines, onClose)
}
