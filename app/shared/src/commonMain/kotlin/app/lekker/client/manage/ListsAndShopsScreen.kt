package app.lekker.client.manage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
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
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShopInput
import app.lekker.shopping.ShoppingListInput
import app.lekker.shopping.ShoppingListSummary

/** The household's shopping lists, and the shops it goes to. */
@Composable
fun ListsAndShopsScreen() {
    val lists = rememberData<List<ShoppingListSummary>>("/api/shopping-lists", "shopping")
    val shops = rememberData<List<ShopDto>>("/api/shops", "shopping")
    val shopNames = shops.value.orEmpty().associate { it.id to it.name }
    var list by remember { mutableStateOf<ShoppingListSummary?>(null) }
    var shop by remember { mutableStateOf<ShopDto?>(null) }
    var adding by remember { mutableStateOf<String?>(null) }

    Page({ Text("Lists and shops") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            item {
                ErrorText(lists.error ?: shops.error)
                Group("Lists", "New list", { adding = "list" }) {
                    RowCard(lists.value.orEmpty(), { it.id }) { l ->
                        OpenRow(l.name, { list = l }, details = shopNames[l.shopId]?.let { "Usually $it" })
                    }
                }
            }
            item {
                Group("Shops", "New shop", { adding = "shop" }) {
                    Text(
                        "Pick a shop when you're out shopping. Lekker remembers the order you tick things off in each shop, " +
                            "and after two trips it sorts the list that way.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RowCard(shops.value.orEmpty(), { it.id }) { s -> OpenRow(s.name, { shop = s }, details = learned(s.trips)) }
                }
            }
        }
    }

    list?.let { ListSheet(it, shops.value.orEmpty(), canDelete = lists.value.orEmpty().size > 1) { list = null } }
    shop?.let { ShopSheet(it) { shop = null } }
    if (adding == "list") ListSheet(null, shops.value.orEmpty(), canDelete = false) { adding = null }
    if (adding == "shop") ShopSheet(null) { adding = null }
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
private fun ListSheet(list: ShoppingListSummary?, shops: List<ShopDto>, canDelete: Boolean, onClose: () -> Unit) {
    val api = LocalLekker.current.api
    var shopId by remember { mutableStateOf(list?.shopId) }
    NameSheet(
        list?.name ?: "New list",
        "shopping",
        onClose,
        onSave = { name ->
            val input = ShoppingListInput(name, shopId)
            if (list == null) {
                api.post<Unit, ShoppingListInput>("/api/shopping-lists", input)
            } else {
                api.patch<Unit, ShoppingListInput>("/api/shopping-lists/${list.id}", input)
            }
        },
        name = list?.name.orEmpty(),
        placeholder = "e.g. Party",
        delete = list?.takeIf { canDelete }?.let {
            Deletion("Delete the ${it.name} list and everything on it?") { api.delete("/api/shopping-lists/${it.id}") }
        },
    ) {
        PickerField(
            "Usual shop",
            shops.find { it.id == shopId }?.name ?: "None",
            listOf(null) + shops,
            { it?.name ?: "None" },
            { shopId = it?.id },
        )
    }
}

@Composable
private fun ShopSheet(shop: ShopDto?, onClose: () -> Unit) {
    val lekker = LocalLekker.current
    val api = lekker.api
    var forgetting by remember { mutableStateOf(false) }
    NameSheet(
        shop?.name ?: "New shop",
        "shopping",
        onClose,
        onSave = { name ->
            if (shop == null) {
                api.post<Unit, ShopInput>("/api/shops", ShopInput(name))
            } else {
                api.patch<Unit, ShopInput>("/api/shops/${shop.id}", ShopInput(name))
            }
        },
        name = shop?.name.orEmpty(),
        placeholder = "e.g. Tesco Extra",
        delete = shop?.let { Deletion("Delete ${it.name}?") { api.delete("/api/shops/${it.id}") } },
    ) { action ->
        if (shop == null || shop.trips == 0) return@NameSheet
        Text(learned(shop.trips), color = MaterialTheme.colorScheme.onSurfaceVariant)
        SecondaryButton("Forget the order", { forgetting = true }, Modifier.fillMaxWidth())
        if (forgetting) {
            Confirm("Forget the order for ${shop.name}?", "Forget", {
                action.run {
                    api.post<Unit, Map<String, String>>("/api/shops/${shop.id}/forget-order", emptyMap())
                    lekker.live.changed("shopping")
                    onClose()
                }
            }, { forgetting = false })
        }
    }
}
