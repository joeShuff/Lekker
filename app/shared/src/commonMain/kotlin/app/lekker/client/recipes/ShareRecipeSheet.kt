package app.lekker.client.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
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
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.rememberShare
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.RecipeShareInput

/** Makes, passes on, sets up and ends the public link of the recipe with this [id]. */
@Composable
fun ShareRecipeSheet(id: Long, onClose: () -> Unit) = Sheet("Share recipe", onClose) {
    val lekker = LocalLekker.current
    val path = "/api/recipes/$id/share"
    val fetched = rememberData<RecipeShare>(path, "recipes")
    val send = rememberShare()
    val change = rememberAction()
    var stopping by remember { mutableStateOf(false) }
    fun save(block: suspend () -> Unit) = change.run {
        block()
        fetched.refresh()
    }

    val share = fetched.value
    val token = share?.token
    when {
        share == null -> if (fetched.error == null) CircularProgressIndicator()
        token == null -> {
            Text(
                "Make a link that anyone can open, without a Lekker account. They can read the recipe but not change it. " +
                    "You can add a password, choose what it shows, and stop sharing at any time.",
            )
            PrimaryButton(
                "Make a public link",
                { save { lekker.api.post<RecipeShare, Map<String, String>>(path, emptyMap()) } },
                Modifier.fillMaxWidth(),
                busy = change.busy,
                icon = Res.drawable.ic_link,
            )
        }
        else -> {
            val url = "${lekker.session.server}/share/$token"
            Text(
                "Anyone with this link${if (share.hasPassword) " and the password" else ""} can read the recipe and its photos, " +
                    "but not change anything. It always shows the latest version.",
            )
            Panel { SelectionContainer { Text(url, style = MaterialTheme.typography.bodyMedium) } }
            PrimaryButton("Send link", { send(url) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_share)
            ShareSettings(share, change.busy) { input, onSaved ->
                save {
                    lekker.api.patch<RecipeShare, RecipeShareInput>(path, input)
                    onSaved()
                }
            }
            LinkButton("Stop sharing", { stopping = true }, color = MaterialTheme.colorScheme.error)
        }
    }
    ErrorText(change.error ?: fetched.error)
    if (stopping) {
        Confirm("Stop sharing? This link will stop working for good.", "Stop sharing", { save { lekker.api.delete(path) } }, { stopping = false })
    }
}

/** What the link shows, and its password. Each change saves straight away. */
@Composable
private fun ShareSettings(share: RecipeShare, busy: Boolean, onChange: (RecipeShareInput, onSaved: () -> Unit) -> Unit) = RowGroup {
    val line = MaterialTheme.colorScheme.surfaceVariant
    fun set(input: RecipeShareInput) = onChange(input) {}
    TickRow(share.showNotes, "Show notes", "The notes at the bottom of the recipe", { set(RecipeShareInput(showNotes = !share.showNotes)) })
    HorizontalDivider(color = line)
    TickRow(
        share.showComments,
        "Show comments",
        "What you wrote each time you ate it, with the date and photos",
        { set(RecipeShareInput(showComments = !share.showComments)) },
    )
    HorizontalDivider(color = line)
    TickRow(share.allowPdf, "Download PDF", "A button to save the recipe as a PDF", { set(RecipeShareInput(allowPdf = !share.allowPdf)) })
    HorizontalDivider(color = line)

    var typing by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Password")
            Text(
                if (share.hasPassword) "Needed to open the link" else "Not needed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!typing) {
            LinkButton(if (share.hasPassword) "Change" else "Add", { typing = true })
            if (share.hasPassword) LinkButton("Remove", { set(RecipeShareInput(password = "")) })
        }
    }
    if (typing) NewPassword(busy, { onChange(RecipeShareInput(password = it)) { typing = false } }, { typing = false })
}

@Composable
private fun NewPassword(busy: Boolean, onSave: (String) -> Unit, onCancel: () -> Unit) {
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Shown as typed: it's for passing on, and Lekker can't show it again.
        val password = rememberTextFieldState()
        Field(
            "New password",
            password,
            hint = "At least 4 characters. Keep a note of it, as it won't be shown again. Anyone who already has the link will need it too.",
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancel", onCancel, Modifier.weight(1f))
            PrimaryButton("Save", { onSave(password.string) }, Modifier.weight(1f), enabled = password.text.length >= 4, busy = busy)
        }
    }
}
