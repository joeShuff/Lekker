package app.lekker.client.imports.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.dayOf
import app.lekker.client.domain.shortDate
import app.lekker.client.domain.today
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_calendar
import app.lekker.client.resources.ic_file_archive
import app.lekker.client.ui.components.DateDialog
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.TapField
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.components.string
import app.lekker.imports.ImportField
import app.lekker.imports.TextKind
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.flow.drop

/** What a field says before anyone changes it, as the server expects it to be sent. */
fun ImportField.initial(): String = when (this) {
    is ImportField.Checkbox -> default.toString()
    is ImportField.Radio -> default
    is ImportField.Dropdown -> default.orEmpty()
    is ImportField.Date -> default.orEmpty()
    is ImportField.Number -> default?.toString().orEmpty()
    is ImportField.Text, is ImportField.FileUpload -> ""
}

/** The fields to show for these [values]: one can depend on a tick or a choice in another. */
fun List<ImportField>.shownFor(values: Map<String, String>): List<ImportField> {
    fun shown(field: ImportField): Boolean {
        val rule = field.showWhen ?: return true
        val other = find { it.id == rule.field } ?: return false
        return shown(other) && values[other.id].orEmpty() == rule.equals
    }
    return filter(::shown)
}

/** The control for one field, by its type. */
@Composable
fun ImportFieldInput(field: ImportField, value: String, file: PlatformFile?, onChange: (String) -> Unit, onFile: (PlatformFile) -> Unit) {
    when (field) {
        is ImportField.Text -> TypedField(field, value, onChange, field.placeholder, field.kind)
        is ImportField.Number -> TypedField(field, value, onChange, null, TextKind.PLAIN, KeyboardType.Number)
        is ImportField.Checkbox -> TickRow(value == "true", field.label, field.help, { onChange((value != "true").toString()) })
        is ImportField.Radio -> Choices(field, value, onChange)
        is ImportField.Dropdown -> Column {
            PickerField(
                field.label,
                field.options.find { it.value == value }?.label ?: "–",
                if (field.required) field.options else listOf(null) + field.options,
                { it?.label ?: "–" },
                { onChange(it?.value.orEmpty()) },
            )
            Help(field.help)
        }
        is ImportField.Date -> Column {
            var open by remember { mutableStateOf(false) }
            val day = value.ifEmpty { null }?.let(::dayOf)
            TapField(field.label, day?.let { "${shortDate(it)} ${it.year}" }.orEmpty(), Res.drawable.ic_calendar, { open = true })
            Help(field.help)
            if (open) DateDialog(day ?: today(), { onChange(it.toString()) }, { open = false })
        }
        is ImportField.FileUpload -> Column {
            // The picker filters by the end of a file's name. For anything else, offer everything.
            val endings = field.accept.takeIf { it.isNotEmpty() && it.all { type -> type.startsWith(".") } }
            val picker = rememberFilePickerLauncher(FileKitType.File(endings?.map { it.drop(1) }?.toSet())) { if (it != null) onFile(it) }
            TapField(field.label, file?.name ?: "Choose a file", Res.drawable.ic_file_archive, { picker.launch() })
            Help(field.help)
        }
    }
}

@Composable
private fun TypedField(
    field: ImportField,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String?,
    kind: TextKind,
    keyboard: KeyboardType = if (kind == TextKind.URL) KeyboardType.Uri else KeyboardType.Unspecified,
) {
    // Not saved with the screen: it may hold a password, and saved ones are written to disk.
    val text = remember { TextFieldState(value) }
    val latest by rememberUpdatedState(onChange)
    LaunchedEffect(text) { snapshotFlow { text.string }.drop(1).collect { latest(it) } }
    Field(
        field.label,
        text,
        hint = field.help,
        placeholder = placeholder,
        password = kind == TextKind.PASSWORD,
        keyboard = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun Choices(field: ImportField.Radio, value: String, onChange: (String) -> Unit) = Column(Modifier.selectableGroup()) {
    Text(field.label, style = MaterialTheme.typography.titleSmall)
    field.options.forEach { option ->
        Row(
            Modifier.fillMaxWidth().selectable(option.value == value, role = Role.RadioButton) { onChange(option.value) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(option.value == value, onClick = null, Modifier.padding(end = 12.dp))
            Text(option.label)
        }
    }
    Help(field.help)
}

@Composable
private fun Help(text: String?) {
    if (text == null) return
    Text(
        text,
        Modifier.padding(start = 16.dp, top = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
