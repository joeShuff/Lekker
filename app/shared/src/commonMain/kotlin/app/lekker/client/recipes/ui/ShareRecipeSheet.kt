package app.lekker.client.recipes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_link
import app.lekker.client.resources.ic_share
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.rememberShare
import app.lekker.recipes.RecipeShare
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Makes, passes on, sets up and ends the public link of the recipe with this [id]. */
@Composable
fun ShareRecipeSheet(id: Long, onClose: () -> Unit) = Sheet("Share recipe", onClose) {
    val viewModel = koinViewModel<ShareRecipeViewModel> { parametersOf(id) }
    val send = rememberShare()
    val share = viewModel.share
    val url = viewModel.url
    when {
        share == null -> if (viewModel.error == null) CircularProgressIndicator()
        url == null -> {
            Text(
                "Make a link that anyone can open, without a Lekker account. They can read the recipe but not change it. " +
                    "You can add a password, choose what it shows, and stop sharing at any time.",
            )
            PrimaryButton(
                "Make a public link",
                viewModel::start,
                Modifier.fillMaxWidth(),
                busy = viewModel.changing.busy,
                icon = Res.drawable.ic_link,
            )
        }
        else -> {
            Text(
                "Anyone with this link${if (share.hasPassword) " and the password" else ""} can read the recipe and its photos, " +
                    "but not change anything. It always shows the latest version.",
            )
            Panel { SelectionContainer { Text(url, style = MaterialTheme.typography.bodyMedium) } }
            PrimaryButton("Send link", { send(url) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_share)
            ShareSettings(share, viewModel)
            LinkButton("Stop sharing", { viewModel.askingToStop = true }, color = MaterialTheme.colorScheme.error)
        }
    }
    ErrorText(viewModel.error)
    if (viewModel.askingToStop) {
        Confirm("Stop sharing? This link will stop working for good.", "Stop sharing", viewModel::stop, { viewModel.askingToStop = false })
    }
}

/** What the link shows, and its password. Each change saves straight away. */
@Composable
private fun ShareSettings(share: RecipeShare, viewModel: ShareRecipeViewModel) = RowGroup {
    val line = MaterialTheme.colorScheme.surfaceVariant
    TickRow(share.showNotes, "Show notes", "The notes at the bottom of the recipe", viewModel::toggleNotes)
    HorizontalDivider(color = line)
    TickRow(
        share.showComments,
        "Show comments",
        "What you wrote each time you ate it, with the date and photos",
        viewModel::toggleComments,
    )
    HorizontalDivider(color = line)
    TickRow(share.allowPdf, "Download PDF", "A button to save the recipe as a PDF", viewModel::togglePdf)
    HorizontalDivider(color = line)

    Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Password")
            Text(
                if (share.hasPassword) "Needed to open the link" else "Not needed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!viewModel.typingPassword) {
            LinkButton(if (share.hasPassword) "Change" else "Add", viewModel::typePassword)
            if (share.hasPassword) LinkButton("Remove", viewModel::removePassword)
        }
    }
    if (viewModel.typingPassword) NewPassword(viewModel)
}

@Composable
private fun NewPassword(viewModel: ShareRecipeViewModel) {
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Shown as typed: it's for passing on, and Lekker can't show it again.
        Field(
            "New password",
            viewModel.password,
            hint = "At least 4 characters. Keep a note of it, as it won't be shown again. Anyone who already has the link will need it too.",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancel", viewModel::cancelPassword, Modifier.weight(1f))
            PrimaryButton(
                "Save",
                viewModel::savePassword,
                Modifier.weight(1f),
                enabled = viewModel.canSavePassword,
                busy = viewModel.changing.busy,
            )
        }
    }
}
