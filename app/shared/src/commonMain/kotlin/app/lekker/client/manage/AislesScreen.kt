package app.lekker.client.manage

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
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
import app.lekker.client.ui.components.moved
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.CategoryInput
import app.lekker.ingredients.CategoryOrder

/** The parts of a shop, in the order they're walked through. */
@Composable
fun AislesScreen() {
    val api = LocalLekker.current.api
    val aisles = rememberData<List<CategoryDto>>("/api/categories", "categories")
    val shown = aisles.value.orEmpty()
    var editing by remember { mutableStateOf<CategoryDto?>(null) }
    var adding by remember { mutableStateOf(false) }

    fun move(from: Int, to: Int) {
        val ids = shown.map { it.id }.moved(from, to)
        aisles.change({ list -> list.sortedBy { ids.indexOf(it.id) } }) {
            api.put<Unit, CategoryOrder>("/api/categories/order", CategoryOrder(ids))
        }
    }

    Page({ Text("Aisles") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding) {
            item {
                Text(
                    "Shopping lists are grouped by aisle until Lekker has learned the order you walk round a shop.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (aisles.error != null) item { ErrorText(aisles.error) }
            item {
                RowCard(shown, { it.id }) { aisle ->
                    val index = shown.indexOf(aisle)
                    OpenRow(aisle.name, { editing = aisle }) { MoveButtons(index, shown.lastIndex) { move(index, it) } }
                }
            }
            item { SecondaryButton("New aisle", { adding = true }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_plus) }
        }
    }

    if (adding) {
        NameSheet("New aisle", "categories", { adding = false }, { api.post<Unit, CategoryInput>("/api/categories", CategoryInput(it)) })
    }
    editing?.let { aisle ->
        NameSheet(
            aisle.name,
            "categories",
            { editing = null },
            { api.patch<Unit, CategoryInput>("/api/categories/${aisle.id}", CategoryInput(it)) },
            name = aisle.name,
            delete = Deletion("Delete ${aisle.name}? What's in it will have no aisle.") { api.delete("/api/categories/${aisle.id}") },
        )
    }
}
