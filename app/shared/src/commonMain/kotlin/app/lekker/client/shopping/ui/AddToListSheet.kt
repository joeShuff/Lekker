package app.lekker.client.shopping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.plan.ui.NOTHING_TO_BUY
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chef_hat
import app.lekker.client.shopping.domain.ListLine
import app.lekker.client.ui.LocalHousehold
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowCard
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.theme.link
import app.lekker.client.units.domain.formatQuantity
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

/** Pick which ingredients to put on a shopping list, or to make. [lines] is null while they're worked out. */
@Composable
fun AddToListSheet(title: String, toBuy: MakeOrBuy, lines: List<ListLine>?, onClose: () -> Unit, onBack: (() -> Unit)? = null) = Sheet(title, onClose) {
    val viewModel = koinViewModel<AddToListViewModel>()
    val target = viewModel.target

    viewModel.added?.let { count ->
        Text("Added $count ${if (count == 1) "item" else "items"} to ${target?.name}.")
        PrimaryButton("Done", onClose, Modifier.fillMaxWidth())
        return@Sheet
    }

    when {
        toBuy.error != null -> ErrorText(toBuy.error)
        lines == null -> CircularProgressIndicator()
        lines.isEmpty() -> Text(NOTHING_TO_BUY, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> RowCard(lines, { it.key }) { line ->
            val recipe = line.madeFrom?.recipeId
            if (recipe != null && line.making) {
                MakingRow(line.label) { toBuy.make(recipe, false) }
                return@RowCard
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TickRow(
                    ticked = viewModel.isTicked(line),
                    line.label,
                    listOfNotNull(
                        line.skipReason,
                        "Bulk stored, to check first".takeIf { viewModel.isBulkStored(line) },
                        line.detail,
                    ).joinToString(" · "),
                    onToggle = { viewModel.toggle(line) },
                    modifier = Modifier.weight(1f),
                    quantity = formatQuantity(line.input.amount, line.input.unit, LocalHousehold.current.unitSystem),
                )
                if (recipe != null) LinkButton("Make it instead", { toBuy.make(recipe, true) })
            }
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
            enabled = target != null && chosen.isNotEmpty() && !toBuy.updating,
            busy = viewModel.adding.busy,
        )
    }
}

/** An ingredient that isn't bought, because it's being made. */
@Composable
private fun MakingRow(name: String, onBuy: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_chef_hat), null, tint = MaterialTheme.colorScheme.link)
        Column(Modifier.weight(1f)) {
            Text(name)
            Text("Making it: what it needs is in this list", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinkButton("Buy it instead", onBuy)
    }
}
