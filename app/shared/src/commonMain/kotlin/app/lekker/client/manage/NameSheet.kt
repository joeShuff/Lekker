package app.lekker.client.manage

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.lekker.client.LocalLekker
import app.lekker.client.ui.components.Action
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.Sheet
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string

/** Deleting what a sheet is about, after asking [question]. */
class Deletion(val question: String, val send: suspend () -> Unit)

/**
 * Names something new, or changes something that has little more to it than a name. Anything else goes in [content].
 * Everything under [topic] is fetched again once it's saved or deleted.
 */
@Composable
fun NameSheet(
    title: String,
    topic: String,
    onClose: () -> Unit,
    onSave: suspend (name: String) -> Unit,
    name: String = "",
    placeholder: String? = null,
    delete: Deletion? = null,
    content: @Composable ColumnScope.(Action) -> Unit = {},
) = Sheet(title, onClose) {
    val lekker = LocalLekker.current
    val text = rememberTextFieldState(name)
    val action = rememberAction()
    var deleting by remember { mutableStateOf(false) }

    fun send(block: suspend () -> Unit) = action.run {
        block()
        lekker.live.changed(topic)
        onClose()
    }

    Field("Name", text, placeholder = placeholder, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    content(action)
    ErrorText(action.error)
    PrimaryButton(
        if (name.isEmpty()) "Add" else "Save",
        { send { onSave(text.string.trim()) } },
        Modifier.fillMaxWidth(),
        enabled = text.text.isNotBlank(),
        busy = action.busy,
    )
    if (delete != null) {
        LinkButton("Delete", { deleting = true }, color = MaterialTheme.colorScheme.error)
        if (deleting) Confirm(delete.question, "Delete", { send(delete.send) }, { deleting = false })
    }
}
