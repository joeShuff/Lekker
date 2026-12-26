package app.lekker.client.shopping.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_circle
import app.lekker.client.resources.ic_trash
import app.lekker.client.units.domain.formatQuantity
import app.lekker.shopping.ShoppingItemDto
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** One thing to buy. Tap to tick it off, hold for its details, swipe left to remove it. */
@Composable
fun ItemRow(
    item: ShoppingItemDto,
    /** Just ticked off: it stays a few seconds, so a slip can be put right by tapping again. */
    ticked: Boolean,
    unitSystem: String,
    showAisle: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val saved = item.id > 0
    val scope = rememberCoroutineScope()
    val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { width -> width * 0.35f })
    SwipeToDismissBox(
        swipe,
        backgroundContent = { RemoveBackground(armed = swipe.targetValue == SwipeToDismissBoxValue.EndToStart) },
        enableDismissFromStartToEnd = false,
        gesturesEnabled = saved && !ticked,
        onDismiss = {
            scope.launch {
                // Back in place first, so the row is whole if the removal is undone.
                swipe.snapTo(SwipeToDismissBoxValue.Settled)
                onRemove()
            }
        },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .combinedClickable(
                    enabled = saved,
                    onClickLabel = if (ticked) "Put back" else "Tick off",
                    onLongClickLabel = "Details",
                    onLongClick = onEdit,
                    onClick = onToggle,
                )
                .semantics {
                    if (saved && !ticked) customActions = listOf(CustomAccessibilityAction("Remove") { onRemove(); true })
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.priority == "urgent") {
                Box(Modifier.width(4.dp).fillMaxHeight().background(MaterialTheme.colorScheme.error))
            }
            Icon(
                painterResource(if (ticked) Res.drawable.ic_check else Res.drawable.ic_circle),
                contentDescription = null,
                Modifier.padding(12.dp),
                tint = if (ticked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            )
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .padding(top = 8.dp, bottom = 8.dp, end = 12.dp)
                    .alpha(if (ticked) 0.5f else if (item.priority == "optional") 0.7f else 1f),
                verticalArrangement = Arrangement.Center,
            ) {
                ItemTitle(item, unitSystem, ticked)
                ItemExtras(item, showAisle)
            }
        }
    }
}

/** The name, with the amount and priority after it. */
@Composable
fun ItemTitle(item: ShoppingItemDto, unitSystem: String, ticked: Boolean = false) {
    val quantity = formatQuantity(item.amount, item.unit, unitSystem)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            item.name,
            Modifier.weight(1f, fill = false),
            fontStyle = if (item.priority == "optional") FontStyle.Italic else null,
            textDecoration = if (ticked) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
        )
        if (quantity.isNotEmpty()) {
            Text(quantity, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when (item.priority) {
            "urgent" -> Surface(shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.errorContainer) {
                Text("URGENT", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelSmall)
            }
            "optional" -> Text("IF SEEN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The small print: note, recipe and tags. */
@Composable
fun ItemExtras(item: ShoppingItemDto, showAisle: Boolean = false) {
    val extras = listOfNotNull(
        item.note?.ifBlank { null },
        item.recipeName?.let { "for $it" },
        *item.tags.map { "#$it" }.toTypedArray(),
        item.categoryName.takeIf { showAisle },
    )
    if (extras.isEmpty()) return
    Text(
        extras.joinToString(" · "),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What shows behind a row as it's swiped. It turns red once letting go would remove it. */
@Composable
private fun RemoveBackground(armed: Boolean) {
    val colours = MaterialTheme.colorScheme
    val text = if (armed) colours.errorContainer else colours.surfaceContainer
    Row(
        Modifier.fillMaxSize().background(if (armed) colours.error else colours.outline).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Remove", color = text, style = MaterialTheme.typography.labelLarge)
        Icon(painterResource(Res.drawable.ic_trash), null, Modifier.size(20.dp), tint = text)
    }
}

/** Something bought lately. Tap to put it back on the list. */
@Composable
fun BoughtRow(item: ShoppingItemDto, onPutBack: () -> Unit, onEdit: () -> Unit) {
    val faded = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClickLabel = "Put back", onLongClickLabel = "Details", onLongClick = onEdit, onClick = onPutBack)
            .padding(16.dp, 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_check), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(item.name, Modifier.weight(1f), color = faded, textDecoration = TextDecoration.LineThrough)
        item.checkedBy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = faded) }
    }
}
