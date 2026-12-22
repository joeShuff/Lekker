package app.lekker.client.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalHousehold
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.offline.AddItems
import app.lekker.client.plan.NOTHING_TO_BUY
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.units.formatQuantity
import app.lekker.ingredients.IngredientDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingListSummary

/** An ingredient that could go on a list. */
class ListLine(
    val key: String,
    val label: String,
    val detail: String? = null,
    /** Why it starts unticked, like having some already. */
    val skipReason: String? = null,
    val input: ShoppingItemInput,
)

/** Pick which ingredients to put on a shopping list. [lines] is null while they're worked out. */
@Composable
fun AddToListSheet(title: String, lines: List<ListLine>?, error: String?, onClose: () -> Unit, onBack: (() -> Unit)? = null) = Sheet(title, onClose) {
    val lekker = LocalLekker.current
    val system = LocalHousehold.current.unitSystem
    val add = rememberAction()
    val lists = rememberData<List<ShoppingListSummary>>("/api/shopping-lists", "shopping").value.orEmpty()
    val library = rememberData<List<IngredientDto>>("/api/ingredients", "ingredients").value
    val bulkStored = remember(library) { library.orEmpty().filter { it.bulkStored }.map { it.id }.toSet() }
    var listId by remember { mutableStateOf<Long?>(null) }
    // Only what was tapped, so the rest can still change while it loads.
    var flipped by remember { mutableStateOf(emptySet<String>()) }
    var added by remember { mutableStateOf<Int?>(null) }
    val target = lists.find { it.id == listId } ?: lists.firstOrNull()

    added?.let { count ->
        Text("Added $count ${if (count == 1) "item" else "items"} to ${target?.name}.")
        PrimaryButton("Done", onClose, Modifier.fillMaxWidth())
        return@Sheet
    }

    val chosen = lines.orEmpty().filter { (it.skipReason == null) != (it.key in flipped) }
    when {
        error != null -> ErrorText(error)
        lines == null -> CircularProgressIndicator()
        lines.isEmpty() -> Text(NOTHING_TO_BUY, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> RowCard(lines, { it.key }) { line ->
            TickRow(
                ticked = line in chosen,
                line.label,
                listOfNotNull(
                    line.skipReason,
                    "Bulk stored, to check first".takeIf { line.input.ingredientId in bulkStored },
                    line.detail,
                ).joinToString(" · "),
                onToggle = { flipped = if (line.key in flipped) flipped - line.key else flipped + line.key },
                quantity = formatQuantity(line.input.amount, line.input.unit, system),
            )
        }
    }
    if (lists.size > 1) PickerField("Add to", target?.name.orEmpty(), lists, { it.name }, { listId = it.id })
    ErrorText(add.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onBack != null) SecondaryButton("Back", onBack)
        PrimaryButton(
            "Add ${chosen.size} to list",
            {
                add.run {
                    val rows = chosen.map { line ->
                        val ingredient = library?.find { it.id == line.input.ingredientId }
                        line.input.toItem(target!!.id, line.label).copy(
                            categoryId = ingredient?.categoryId,
                            categoryName = ingredient?.categoryName,
                            checkIfNeeded = ingredient?.bulkStored == true && line.input.recipeId != null,
                        )
                    }
                    lekker.outbox.save(AddItems(target!!.id, chosen.map { it.input }, rows))
                    added = chosen.size
                }
            },
            Modifier.weight(1f),
            enabled = target != null && chosen.isNotEmpty(),
            busy = add.busy,
        )
    }
}
