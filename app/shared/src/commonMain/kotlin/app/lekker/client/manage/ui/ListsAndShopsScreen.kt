package app.lekker.client.manage.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.manage.ui.ListsAndShopsSheet.OfList
import app.lekker.client.manage.ui.ListsAndShopsSheet.OfShop
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.components.Sheet
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingListSummary
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The household's shopping lists, and the shops it goes to. */
@Composable
fun ListsAndShopsScreen(viewModel: ListsAndShopsViewModel = koinViewModel()) {
    Page({ Text("Lists and shops") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            item {
                ErrorText(viewModel.error)
                Group("Lists", "New list", { viewModel.sheet = OfList(null) }) {
                    RowCard(viewModel.lists, { it.id }) { l ->
                        OpenRow(l.name, { viewModel.sheet = OfList(l) }, details = viewModel.usualShop(l)?.let { "Usually $it" })
                    }
                }
            }
            item {
                Group("Shops", "New shop", { viewModel.sheet = OfShop(null) }) {
                    Text(
                        "Pick a shop when you're out shopping. Lekker remembers the order you tick things off in each shop, " +
                            "and after two trips it sorts the list that way.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RowCard(viewModel.shops, { it.id }) { s -> OpenRow(s.name, { viewModel.sheet = OfShop(s) }, details = learned(s.trips)) }
                }
            }
        }
    }

    val close = { viewModel.sheet = null }
    when (val sheet = viewModel.sheet) {
        is OfList -> ListSheet(sheet.list, close)
        is OfShop -> ShopSheet(sheet.shop, close)
        null -> {}
    }
}

private fun learned(trips: Int) = when (trips) {
    0 -> "No trips yet"
    1 -> "Learned from 1 trip"
    else -> "Learned from $trips trips"
}

@Composable
private fun Group(title: String, add: String, onAdd: () -> Unit, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title)
        content()
        SecondaryButton(add, onAdd, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus)
    }
}

@Composable
private fun ListSheet(list: ShoppingListSummary?, onClose: () -> Unit) = Sheet(list?.name ?: "New list", onClose) {
    val viewModel = koinViewModel<ListViewModel> { parametersOf(list) }
    NameForm(viewModel, onClose, placeholder = "e.g. Party") {
        PickerField("Usual shop", viewModel.shop?.name ?: "None", listOf(null) + viewModel.shops, { it?.name ?: "None" }, viewModel::chooseShop)
    }
}

@Composable
private fun ShopSheet(shop: ShopDto?, onClose: () -> Unit) = Sheet(shop?.name ?: "New shop", onClose) {
    val viewModel = koinViewModel<ShopViewModel> { parametersOf(shop) }
    NameForm(viewModel, onClose, placeholder = "e.g. Tesco Extra") {
        if (viewModel.trips == 0) return@NameForm
        Text(learned(viewModel.trips), color = MaterialTheme.colorScheme.onSurfaceVariant)
        SecondaryButton("Forget the order", { viewModel.askingToForget = true }, Modifier.fillMaxWidth())
        if (viewModel.askingToForget) {
            Confirm("Forget the order for ${shop?.name}?", "Forget", viewModel::forgetOrder, { viewModel.askingToForget = false })
        }
    }
}
