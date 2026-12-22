package app.lekker.client.shopping

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_package_open
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.shopping.ShoppingItemDto
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

private const val UNDO_MS = 8_000L

data class Answer(val item: ShoppingItemDto, val needed: Boolean)

/**
 * Bulk stored ingredients that recipes put on the list. Someone looks in the cupboard before
 * the shop: what's needed joins the list below, and what's already there comes off.
 */
@Composable
fun CheckIfNeeded(
    items: List<ShoppingItemDto>,
    unitSystem: String,
    last: Answer?,
    onEdit: (ShoppingItemDto) -> Unit,
    onAnswer: (Answer) -> Unit,
    onUndo: (Answer) -> Unit,
    onUndoOver: () -> Unit,
) {
    LaunchedEffect(last) {
        if (last != null) {
            delay(UNDO_MS)
            onUndoOver()
        }
    }
    val saffron = MaterialTheme.colorScheme.tertiary
    Surface(
        shape = MaterialTheme.shapes.large,
        color = saffron.copy(alpha = 0.1f).compositeOver(MaterialTheme.colorScheme.background),
        border = BorderStroke(1.dp, saffron.copy(alpha = 0.5f)),
    ) {
        Column {
            Row(Modifier.padding(16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(Res.drawable.ic_package_open), null, Modifier.size(20.dp), tint = saffron)
                Column {
                    Text(
                        "Check if needed" + if (items.isNotEmpty()) " (${items.size})" else "",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        if (items.isEmpty()) "All checked. You're ready to shop." else "You store these in bulk. See if there's enough before you go.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items.forEach { item ->
                HorizontalDivider(color = saffron.copy(alpha = 0.25f))
                Row(
                    Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).clickable(onClickLabel = "Details") { onEdit(item) }.padding(vertical = 8.dp)) {
                        ItemTitle(item, unitSystem)
                        ItemExtras(item)
                    }
                    val padding = PaddingValues(horizontal = 12.dp)
                    SecondaryButton(
                        "Have it",
                        { onAnswer(Answer(item, needed = false)) },
                        Modifier.semantics { contentDescription = "Have enough ${item.name}, take it off the list" },
                        contentPadding = padding,
                    )
                    PrimaryButton(
                        "Need it",
                        { onAnswer(Answer(item, needed = true)) },
                        Modifier.semantics { contentDescription = "Need ${item.name}, add it to the shopping" },
                        contentPadding = padding,
                    )
                }
            }
            if (last != null) {
                HorizontalDivider(color = saffron.copy(alpha = 0.25f))
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (last.needed) "${last.item.name} is on your list" else "${last.item.name} taken off",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinkButton("Undo", { onUndo(last) })
                }
            }
        }
    }
}
