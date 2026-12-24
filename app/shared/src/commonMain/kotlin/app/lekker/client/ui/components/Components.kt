package app.lekker.client.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.allCaps
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chevron_right
import app.lekker.client.resources.ic_square
import app.lekker.client.resources.ic_square_checked
import app.lekker.client.resources.logo
import app.lekker.client.ui.theme.link
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** The Lekker mark and wordmark. See BRANDING.md. */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(Res.drawable.logo), contentDescription = null, Modifier.size(56.dp))
        Text("lekker", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** The main button of a form. Shows a spinner while [busy]. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    icon: DrawableResource? = null,
) {
    Button(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled = enabled && !busy,
        shape = MaterialTheme.shapes.medium,
        contentPadding = contentPadding,
    ) {
        ButtonLabel(text, busy, icon)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    icon: DrawableResource? = null,
) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled = enabled && !busy,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.link),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = contentPadding,
    ) {
        ButtonLabel(text, busy, icon)
    }
}

@Composable
private fun ButtonLabel(text: String, busy: Boolean, icon: DrawableResource?) {
    if (busy) {
        CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
    } else if (icon != null) {
        Icon(painterResource(icon), null, Modifier.padding(end = 6.dp).size(18.dp))
    }
    Text(text)
}

@Composable
fun LinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: DrawableResource? = null,
    color: Color = MaterialTheme.colorScheme.link,
) {
    TextButton(onClick, modifier, colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.padding(end = 4.dp).size(18.dp))
        Text(text)
    }
}

/** What has been typed so far. */
val TextFieldState.string: String get() = text.toString()

/**
 * A labelled text box, growing from [lines] when there are more than one. [autofill] tells password managers what goes in it. [onDone] makes the keyboard's button submit.
 * For a [password], keep [state] with a plain `remember`: a saved one is written to disk when the phone puts the app away.
 */
@Composable
fun Field(
    label: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    hint: String? = null,
    placeholder: String? = null,
    lines: Int = 1,
    password: Boolean = false,
    capitals: Boolean = false,
    enabled: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    autofill: ContentType? = null,
    onDone: (() -> Unit)? = null,
) {
    val fieldModifier = modifier.fillMaxWidth().semantics { if (autofill != null) contentType = autofill }
    val options = keyboard.copy(imeAction = if (lines > 1) ImeAction.Default else if (onDone != null) ImeAction.Done else ImeAction.Next)
    val onKeyboardAction = onDone?.let { KeyboardActionHandler { _ -> it() } }
    val colors = fieldColours()
    if (password) {
        OutlinedSecureTextField(
            state,
            fieldModifier,
            enabled = enabled,
            label = { Text(label) },
            supportingText = hint?.let { { Text(it) } },
            keyboardOptions = options,
            onKeyboardAction = onKeyboardAction,
            shape = MaterialTheme.shapes.medium,
            colors = colors,
        )
    } else {
        OutlinedTextField(
            state,
            fieldModifier,
            enabled = enabled,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it) } },
            supportingText = hint?.let { { Text(it) } },
            inputTransformation = if (capitals) InputTransformation.allCaps(LocalLocale.current) else null,
            lineLimits = if (lines == 1) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = lines),
            keyboardOptions = options,
            onKeyboardAction = onKeyboardAction,
            shape = MaterialTheme.shapes.medium,
            colors = colors,
        )
    }
}

@Composable
internal fun fieldColours() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    focusedLabelColor = MaterialTheme.colorScheme.link,
)

@Composable
fun ErrorText(message: String?, modifier: Modifier = Modifier) {
    if (message == null) return
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
        Text(message, Modifier.padding(12.dp, 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A white panel that groups related things. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** The name above a group of rows. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, icon: DrawableResource? = null) {
    val colour = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.padding(start = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(14.dp), tint = colour)
        Text(text.uppercase(), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = colour)
    }
}

/** Rows on one card, with lines between them. */
@Composable
fun <T> RowCard(items: List<T>, id: (T) -> Any, row: @Composable (T) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            items.forEachIndexed { index, item ->
                key(id(item)) {
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    row(item)
                }
            }
        }
    }
}

/** Rows on one card that are written out one by one. */
@Composable
fun RowGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) { Column(content = content) }
}

/** Instead of a list with nothing in it. */
@Composable
fun Empty(icon: DrawableResource, title: String, text: String? = null) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp, 48.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (text != null) {
            Text(
                text,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A few choices side by side, one of them picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Segments(options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(option == selected, { onSelect(option) }, SegmentedButtonDefaults.itemShape(index, options.size)) {
                Text(name(option), maxLines = 1)
            }
        }
    }
}

/** Asks before doing something that can't be undone. */
@Composable
fun Confirm(question: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismiss,
        confirmButton = {
            LinkButton(action, {
                onDismiss()
                onConfirm()
            }, color = MaterialTheme.colorScheme.error)
        },
        dismissButton = { LinkButton("Cancel", onDismiss) },
        text = { Text(question, style = MaterialTheme.typography.bodyLarge) },
    )
}

/** A row in a list of things to tick. */
@Composable
fun TickRow(ticked: Boolean, title: String, details: String?, onToggle: () -> Unit, modifier: Modifier = Modifier, quantity: String = "") {
    val colours = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().toggleable(ticked, role = Role.Checkbox) { onToggle() }.heightIn(min = 48.dp).padding(12.dp, 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (ticked) Res.drawable.ic_square_checked else Res.drawable.ic_square),
            null,
            tint = if (ticked) colours.primary else colours.outline,
        )
        Column(Modifier.weight(1f).alpha(if (ticked) 1f else 0.6f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, Modifier.weight(1f, fill = false))
                if (quantity.isNotEmpty()) Text(quantity, color = colours.onSurfaceVariant)
            }
            if (!details.isNullOrEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = colours.onSurfaceVariant)
        }
    }
}

/** A row that opens something, with an arrow at the end unless there's something else to say there. */
@Composable
fun OpenRow(
    title: String,
    onClick: () -> Unit,
    details: String? = null,
    icon: DrawableResource? = null,
    end: @Composable RowScope.() -> Unit = {
        Icon(painterResource(Res.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
    },
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(16.dp, 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.link)
        Column(Modifier.weight(1f)) {
            Text(title)
            if (details != null) {
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        end()
    }
}
