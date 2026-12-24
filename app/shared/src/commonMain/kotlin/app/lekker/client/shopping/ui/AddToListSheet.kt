package app.lekker.client.shopping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.plan.ui.NOTHING_TO_BUY
import app.lekker.client.shopping.domain.ListLine
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import app.lekker.client.units.domain.formatQuantity
import org.koin.compose.viewmodel.koinViewModel

/** Pick which ingredients to put on a shopping list. [lines] is null while they're worked out. */
@Composable
fun AddToListSheet(title: String, lines: List<ListLine>?, error: String?, onClose: () -> Unit, onBack: (() -> Unit)? = null) = Sheet(title, onClose) {
    val viewModel = koinViewModel<AddToListViewModel>()
    val target = viewModel.target

    viewModel.added?.let { count ->
        Text("Added $count ${if (count == 1) "item" else "items"} to ${target?.name}.")
        PrimaryButton("Done", onClose, Modifier.fillMaxWidth())
        return@Sheet
    }

    when {
        error != null -> ErrorText(error)
        lines == null -> CircularProgressIndicator()
        lines.isEmpty() -> Text(NOTHING_TO_BUY, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> RowCard(lines, { it.key }) { line ->
            TickRow(
                ticked = viewModel.isTicked(line),
                line.label,
                listOfNotNull(
                    line.skipReason,
                    "Bulk stored, to check first".takeIf { viewModel.isBulkStored(line) },
                    line.detail,
                ).joinToString(" · "),
                onToggle = { viewModel.toggle(line) },
                quantity = formatQuantity(line.input.amount, line.input.unit, LocalHousehold.current.unitSystem),
            )
        }
    }
    val lists = viewModel.lists
    if (lists.size > 1) PickerField("Add to", target?.name.orEmpty(), lists, { it.name }, viewModel::chooseList)
    ErrorText(viewModel.adding.error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onBack != null) SecondaryButton("Back", onBack)
        val chosen = lines.orEmpty().filter(viewModel::isTicked)
        PrimaryButton(
            "Add ${chosen.size} to list",
            { viewModel.add(chosen) },
            Modifier.weight(1f),
            enabled = target != null && chosen.isNotEmpty(),
            busy = viewModel.adding.busy,
        )
    }
}
