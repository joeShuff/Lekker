package app.lekker.client.shopping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_pencil
import app.lekker.client.resources.ic_plus
import app.lekker.client.resources.ic_trash
import app.lekker.client.resources.ic_undo
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.shopping.domain.eventTime
import app.lekker.client.shopping.domain.lines
import app.lekker.client.shopping.domain.title
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.watch
import app.lekker.shopping.ItemEventDto
import app.lekker.shopping.ShoppingItemDto
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Everything that has happened to a shopping item. */
class ItemHistoryViewModel(itemId: Long, shopping: ShoppingRepository) : ViewModel() {
    private val history = watch(shopping.history(itemId))

    /** Newest first. Null until they've loaded. */
    val events: List<ItemEventDto>? get() = history.value
}

/** Who added an item and why, and everything that has happened to it since. */
@Composable
fun ItemHistory(item: ShoppingItemDto) {
    val viewModel = koinViewModel<ItemHistoryViewModel> { parametersOf(item.id) }
    val events = viewModel.events
    if (events == null) {
        // Without a signal there's still what came with the list.
        item.addedBy?.let { Faint("Added by $it" + item.recipeName?.let { recipe -> " for $recipe" }.orEmpty()) }
        return
    }
    if (events.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("History")
        events.forEach { EventRow(it) }
    }
}

@Composable
private fun EventRow(event: ItemEventDto) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val icon = when (event.kind) {
        "added", "added_more" -> Res.drawable.ic_plus
        "ticked" -> Res.drawable.ic_check
        "unticked" -> Res.drawable.ic_undo
        "removed" -> Res.drawable.ic_trash
        else -> Res.drawable.ic_pencil
    }
    Surface(Modifier.size(28.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(16.dp)) }
    }
    Column(Modifier.weight(1f)) {
        Text(event.title, style = MaterialTheme.typography.bodyMedium)
        event.lines(LocalHousehold.current.unitSystem).forEach { Faint(it) }
    }
    Faint(eventTime(event.at))
}

@Composable
private fun Faint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
