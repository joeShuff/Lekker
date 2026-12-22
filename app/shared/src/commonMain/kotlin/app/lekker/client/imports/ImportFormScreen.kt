package app.lekker.client.imports

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.ui.ImportRunRoute
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.rememberAction
import app.lekker.imports.ImportActionDto
import app.lekker.imports.ImportField
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportRunDto
import io.github.vinceglb.filekit.PlatformFile

/** Added by the server to every import that can be previewed. It goes last, after any fields that come from connecting. */
private const val PREVIEW = "preview"

/** The form for one way of importing, drawn from the fields its plugin asks for. */
@Composable
fun ImportFormScreen(provider: String, action: String) {
    val providers = rememberData<List<ImportProviderDto>>("/api/import/providers", "imports")
    val found = providers.value?.find { it.id == provider }?.actions?.find { it.id == action }
    Page({ Text(found?.name ?: "Import") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 16.dp) {
            item {
                when {
                    found != null -> Text(found.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    providers.error != null -> ErrorText(providers.error)
                    providers.value == null -> CircularProgressIndicator()
                    else -> Text("This server can't do that import.")
                }
            }
            if (found != null) item { ImportForm("/api/import/$provider/$action", found) }
        }
    }
}

@Composable
private fun ImportForm(path: String, action: ImportActionDto) = Panel {
    val lekker = LocalLekker.current
    val navigator = LocalNavigator.current
    val send = rememberAction()
    var values by remember { mutableStateOf(action.fields.associate { it.id to it.initial() }) }
    var files by remember { mutableStateOf(emptyMap<String, PlatformFile>()) }
    // Fields that only exist once connected, such as Tandoor's meal types.
    var connected by remember { mutableStateOf<List<ImportField>?>(null) }

    val (preview, base) = action.fields.partition { it.id == PREVIEW }
    val connecting = action.connect && connected == null
    val fields = if (connecting) base else base + connected.orEmpty() + preview
    val shown = fields.shownFor(values)

    fun change(field: ImportField, value: String) {
        values = values + (field.id to value)
        send.clearError()
        // It has to connect again once what it connected with has changed.
        if (field is ImportField.Text && field in base) connected = null
    }

    shown.forEach { field ->
        key(field.id) {
            ImportFieldInput(
                field,
                values[field.id].orEmpty(),
                files[field.id],
                onChange = { change(field, it) },
                onFile = {
                    files = files + (field.id to it)
                    send.clearError()
                },
            )
        }
    }
    if (!connected.isNullOrEmpty()) Text("Connected. Check the settings above, then carry on.")
    ErrorText(send.error)
    PrimaryButton(
        if (connecting) "Connect" else if (values[PREVIEW] == "true") "Preview" else "Import",
        {
            val filled = shown.mapNotNull { f -> values[f.id]?.ifEmpty { null }?.let { f.id to it } }.toMap()
            val picked = files.filterKeys { id -> shown.any { it.id == id } }
            send.run {
                if (connecting) {
                    val extra = lekker.api.postForm<List<ImportField>>("$path/connect", filled)
                    values = extra.associate { it.id to it.initial() } + values
                    connected = extra
                } else {
                    val run = lekker.api.postForm<ImportRunDto>(path, filled, picked)
                    lekker.live.changed("imports")
                    navigator.replace(ImportRunRoute(run.id))
                }
            }
        },
        Modifier.fillMaxWidth(),
        busy = send.busy,
    )
}
