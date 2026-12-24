package app.lekker.client.manage.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.lekker.client.ui.WhenDone
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.PrimaryButton

/** The boxes and buttons for something that has little more to it than a name. Anything else goes in [content]. */
@Composable
fun NameForm(viewModel: NamingViewModel, onDone: () -> Unit, placeholder: String? = null, content: @Composable () -> Unit = {}) {
    WhenDone(viewModel.saving, onDone)
    Field("Name", viewModel.name, placeholder = placeholder, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    content()
    ErrorText(viewModel.saving.error)
    PrimaryButton(
        if (viewModel.isNew) "Add" else "Save",
        viewModel::save,
        Modifier.fillMaxWidth(),
        enabled = viewModel.ready,
        busy = viewModel.saving.busy,
    )
    viewModel.deleteQuestion?.let { question ->
        LinkButton("Delete", { viewModel.askingToDelete = true }, color = MaterialTheme.colorScheme.error)
        if (viewModel.askingToDelete) Confirm(question, "Delete", viewModel::delete, { viewModel.askingToDelete = false })
    }
}
