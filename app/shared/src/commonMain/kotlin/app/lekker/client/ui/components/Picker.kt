package app.lekker.client.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_chevron_down
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Text that opens a menu, for choosing what a page shows. [label] says what it chooses, for screen readers. */
@Composable
fun <T> Picker(
    label: String,
    current: String,
    options: List<T>,
    name: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    MenuBox(options, name, onSelect, modifier) { open ->
        Row(
            Modifier.clickable(onClickLabel = "Change $label", role = Role.DropdownList, onClick = open).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(current, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
            TrailingIcon(Res.drawable.ic_chevron_down)
        }
    }
}

/** A form field that opens a menu. */
@Composable
fun <T> PickerField(
    label: String,
    current: String,
    options: List<T>,
    name: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    MenuBox(options, name, onSelect, modifier) { open -> TapField(label, current, Res.drawable.ic_chevron_down, open) }
}

/** Looks like a form field, but tapping it opens something to choose from. */
@Composable
fun TapField(label: String, current: String, icon: DrawableResource, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier) {
        OutlinedTextField(
            state = remember(current) { TextFieldState(current) },
            // Only there for its looks: the layer on top does the work, so nobody can type in it.
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            readOnly = true,
            lineLimits = TextFieldLineLimits.SingleLine,
            label = { Text(label) },
            trailingIcon = { TrailingIcon(icon) },
            shape = MaterialTheme.shapes.medium,
            colors = fieldColours(),
        )
        Box(
            Modifier
                .matchParentSize()
                .clickable(onClickLabel = "Change $label", role = Role.DropdownList, onClick = onClick)
                .semantics { contentDescription = "$label: $current" },
        )
    }
}

@Composable
private fun <T> MenuBox(
    options: List<T>,
    name: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.(open: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        content { open = true }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 400.dp)) {
            options.forEach { option ->
                DropdownMenuItem({ Text(name(option)) }, {
                    open = false
                    onSelect(option)
                })
            }
        }
    }
}

@Composable
private fun TrailingIcon(icon: DrawableResource) = Icon(
    painterResource(icon),
    contentDescription = null,
    Modifier.size(18.dp),
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)
