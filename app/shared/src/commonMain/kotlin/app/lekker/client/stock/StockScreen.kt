package app.lekker.client.stock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalHousehold
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_fridge
import app.lekker.client.resources.ic_history
import app.lekker.client.resources.ic_package
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.ago
import app.lekker.client.ui.components.Empty
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.Photo
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.dayOf
import app.lekker.client.ui.shortDate
import app.lekker.client.ui.theme.link
import app.lekker.client.units.formatNumber
import app.lekker.client.units.formatQuantity
import app.lekker.stock.LocationDto
import app.lekker.stock.StockEventDto
import app.lekker.stock.StockItemDto
import app.lekker.stock.UseRequest
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

fun locationIcon(kind: String): DrawableResource = when (kind) {
    "freezer" -> Res.drawable.ic_freezer
    "fridge" -> Res.drawable.ic_fridge
    else -> Res.drawable.ic_package
}

/** "2 portions" or "500g". */
fun quantityLabel(quantity: Double, unit: String?, system: String): String =
    if (unit != null) formatQuantity(quantity, unit, system)
    else "${formatNumber(quantity, useFractions = true)} ${if (quantity == 1.0) "portion" else "portions"}"

/** What's left after using some of an item, or null when that was all of it. */
fun StockItemDto.using(amount: Double): StockItemDto? = (quantity - amount).takeIf { it > 1e-9 }?.let { copy(quantity = it) }

/** What's in the freezer, fridge and cupboard. */
@Composable
fun StockScreen() {
    val api = LocalLekker.current.api
    val places = rememberData<List<LocationDto>>("/api/storage", "stock")
    val stock = rememberData<List<StockItemDto>>("/api/stock", "stock")
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<StockItemDto?>(null) }

    val all = places.value.orEmpty()
    // The chosen place may have been deleted since.
    val place = all.find { it.id == chosen }
    val items = stock.value.orEmpty().filter { place == null || it.locationId == place.id }

    fun use(item: StockItemDto) {
        val left = item.using(if (item.unit != null) item.quantity else 1.0)
        stock.change({ list -> list.mapNotNull { if (it.id == item.id) left else it } }) {
            api.post<Unit, UseRequest>("/api/stock/${item.id}/use", UseRequest(item.quantity - (left?.quantity ?: 0.0)))
        }
    }

    Page(
        title = { Text("Freezer & fridge") },
        actions = {
            IconButton({ showHistory = !showHistory }) {
                Icon(painterResource(Res.drawable.ic_history), "History", tint = MaterialTheme.colorScheme.link)
            }
            LinkButton("Add", { adding = true }, icon = Res.drawable.ic_plus)
        },
    ) { padding ->
        PageList(padding) {
            item(key = "places") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(place == null, { chosen = null }, { Text("Everything") })
                    all.forEach { l ->
                        FilterChip(place == l, { chosen = l.id }, { Text(l.name + if (l.itemCount > 0) " (${l.itemCount})" else "") })
                    }
                }
            }
            val error = stock.error ?: places.error
            if (error != null) item(key = "error") { ErrorText(error) }
            when {
                stock.value == null || places.value == null -> if (error == null) item(key = "loading") { CircularProgressIndicator() }
                items.isEmpty() -> item(key = "empty") {
                    Empty(Res.drawable.ic_freezer, "Nothing put away", "Freeze the spare portions when you cook, and they'll show up here.")
                }
                else -> all.forEach { l ->
                    val here = items.filter { it.locationId == l.id }
                    if (here.isNotEmpty()) {
                        item(key = l.id) {
                            Column {
                                SectionLabel(l.name, icon = locationIcon(l.kind))
                                RowCard(here, { it.id }) { StockRow(it, onEdit = { editing = it }, onUse = { use(it) }) }
                            }
                        }
                    }
                }
            }
            if (showHistory) item(key = "history") { StockHistory() }
        }
    }

    if (adding) AddStockSheet(onClose = { adding = false })
    editing?.let { EditStockSheet(it, all, onClose = { editing = null }) }
}

@Composable
private fun StockRow(item: StockItemDto, onEdit: () -> Unit, onUse: () -> Unit) {
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.clickable(onClickLabel = "Details", onClick = onEdit).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val square = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)
        if (item.recipeId != null) {
            val navigator = LocalNavigator.current
            Photo(
                item.recipeCoverPhotoId,
                square.clickable(onClickLabel = "Open recipe") { navigator.open(RecipeRoute(item.recipeId)) },
                thumbnail = true,
                description = "Recipe",
            )
        } else {
            Box(square.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(painterResource(locationIcon(item.locationKind)), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.link)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val day = dayOf(item.addedAt)
            Text(
                "${quantityLabel(item.quantity, item.unit, LocalHousehold.current.unitSystem)} · added ${shortDate(day)} (${ago(day)})",
                style = MaterialTheme.typography.bodySmall,
                color = faint,
            )
            item.note?.ifBlank { null }?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = faint)
            }
        }
        SecondaryButton(
            if (item.unit != null) "Use all" else "Use 1",
            onUse,
            Modifier.semantics { contentDescription = if (item.unit != null) "Use all the ${item.name}" else "Use one ${item.name}" },
            contentPadding = PaddingValues(horizontal = 12.dp),
        )
    }
}

@Composable
private fun StockHistory() {
    val events = rememberData<List<StockEventDto>>("/api/stock/history", "stock")
    val system = LocalHousehold.current.unitSystem
    Column {
        SectionLabel("History")
        Panel {
            ErrorText(events.error)
            events.value?.forEach { e ->
                Row {
                    Text(
                        shortDate(dayOf(e.at)),
                        Modifier.width(64.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(historyLine(e, system), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (events.value?.isEmpty() == true) Text("Nothing yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Joe put 2 portions of Curry in the freezer". */
fun historyLine(event: StockEventDto, system: String): String {
    val (did, where) = when (event.kind) {
        "added" -> "put" to "in"
        "moved" -> "moved" to "to"
        "used" -> "used" to "from"
        else -> "threw out" to "from"
    }
    val amount = quantityLabel(event.quantity, event.unit, system)
    return "${event.by ?: "Someone"} $did $amount of ${event.name} $where the ${event.locationName.lowercase()}"
}
