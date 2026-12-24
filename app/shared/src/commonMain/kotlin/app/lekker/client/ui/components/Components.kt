package app.lekker.client.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.allCaps
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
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
) {
    Button(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled = enabled && !busy,
        shape = MaterialTheme.shapes.medium,
        contentPadding = contentPadding,
    ) {
        ButtonLabel(text, busy)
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
        ButtonLabel(text, busy)
    }
}

@Composable
private fun ButtonLabel(text: String, busy: Boolean) {
    if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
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
 * A labelled text box. [autofill] tells password managers what goes in it. [onDone] makes the keyboard's button submit.
 * For a [password], keep [state] with a plain `remember`: a saved one is written to disk when the phone puts the app away.
 */
@Composable
fun Field(
    label: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    hint: String? = null,
    placeholder: String? = null,
    password: Boolean = false,
    capitals: Boolean = false,
    enabled: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    autofill: ContentType? = null,
    onDone: (() -> Unit)? = null,
) {
    val fieldModifier = modifier.fillMaxWidth().semantics { if (autofill != null) contentType = autofill }
    val options = keyboard.copy(imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next)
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
            lineLimits = TextFieldLineLimits.SingleLine,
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
