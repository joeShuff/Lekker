package app.lekker.client.imports.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.ui.ImportRunRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The form for one way of importing, drawn from the fields its plugin asks for. A [link] shared from another app is filled in already. */
@Composable
fun ImportFormScreen(
    provider: String,
    action: String,
    link: String = "",
    // Sharing another link while this is open starts again.
    viewModel: ImportFormViewModel = koinViewModel(key = "$provider $action $link") { parametersOf(provider, action, link) },
) {
    val navigator = LocalNavigator.current
    viewModel.startedRun?.let { id -> LaunchedEffect(id) { navigator.replace(ImportRunRoute(id)) } }
    val form = viewModel.form
    Page({ Text(form?.name ?: "Import") }, back = navigator::back) { padding ->
        PageList(padding, spacing = 16.dp) {
            item {
                when {
                    form != null -> Text(form.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    viewModel.error != null -> ErrorText(viewModel.error)
                    viewModel.loading -> CircularProgressIndicator()
                    else -> Text("This server can't do that import.")
                }
            }
            if (form != null) item { ImportForm(viewModel) }
        }
    }
}

@Composable
private fun ImportForm(viewModel: ImportFormViewModel) = Panel {
    viewModel.shown.forEach { field ->
        key(field.id) {
            ImportFieldInput(
                field,
                viewModel.value(field),
                viewModel.file(field),
                onChange = { viewModel.change(field, it) },
                onFile = { viewModel.choose(field, it) },
            )
        }
    }
    if (viewModel.connected) Text("Connected. Check the settings above, then carry on.")
    ErrorText(viewModel.sending.error)
    PrimaryButton(
        when {
            viewModel.connecting -> "Connect"
            viewModel.previewing -> "Preview"
            else -> "Import"
        },
        viewModel::send,
        Modifier.fillMaxWidth(),
        busy = viewModel.sending.busy,
    )
}
