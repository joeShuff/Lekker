package app.lekker.client.manage.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.MoveButtons
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.ingredients.CategoryDto
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The parts of a shop, in the order they're walked through. */
@Composable
fun AislesScreen(viewModel: AislesViewModel = koinViewModel()) {
    Page({ Text("Aisles") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding) {
            item {
                Text(
                    "Shopping lists are grouped by aisle until Lekker has learned the order you walk round a shop.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (viewModel.error != null) item { ErrorText(viewModel.error) }
            item {
                val aisles = viewModel.aisles
                RowCard(aisles, { it.id }) { aisle ->
                    val index = aisles.indexOf(aisle)
                    OpenRow(aisle.name, { viewModel.editing = aisle }) { MoveButtons(index, aisles.lastIndex) { viewModel.move(index, it) } }
                }
            }
            item { SecondaryButton("New aisle", { viewModel.adding = true }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus) }
        }
    }

    if (viewModel.adding) AisleSheet(null) { viewModel.adding = false }
    viewModel.editing?.let { AisleSheet(it) { viewModel.editing = null } }
}

@Composable
private fun AisleSheet(aisle: CategoryDto?, onClose: () -> Unit) = Sheet(aisle?.name ?: "New aisle", onClose) {
    NameForm(koinViewModel<AisleViewModel> { parametersOf(aisle) }, onClose)
}
