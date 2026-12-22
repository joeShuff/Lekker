package app.lekker.client.shopping

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_plus
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.string
import app.lekker.client.ui.theme.link
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.Suggestion
import app.lekker.shopping.SuggestionVariant
import org.jetbrains.compose.resources.painterResource

/** Tapping the priority button goes round these. */
private val nextPriority = mapOf("normal" to "urgent", "urgent" to "optional", "optional" to "normal")

fun priorityName(priority: String) = when (priority) {
    "urgent" -> "Urgent"
    "optional" -> "If seen"
    else -> "Normal"
}

/** The box at the top for adding things, with suggestions from what's been bought before. */
@Composable
fun QuickAdd(store: ShoppingStore, modifier: Modifier = Modifier) {
    val text = rememberTextFieldState()
    var priority by rememberSaveable { mutableStateOf("normal") }
    val matches by remember(store) { derivedStateOf { matchSuggestions(store.suggestions, text.string) } }

    fun add(input: ShoppingItemInput) {
        store.add(input.copy(priority = priority))
        text.clearText()
        priority = "normal"
    }

    // Without a variant the item goes on bare: no note, no tags, even if it had them last time.
    fun pick(suggestion: Suggestion, variant: SuggestionVariant? = null) {
        val item = ShoppingItemInput(ingredientId = suggestion.ingredientId, note = variant?.note, tags = variant?.tags.orEmpty())
        val prefix = matches.prefix
        add(if (prefix.isEmpty()) item.copy(name = suggestion.name) else item.copy(text = "$prefix ${suggestion.name}"))
    }

    fun submit() {
        val typed = text.string.trim()
        if (typed.isEmpty()) return
        val exact = matches.suggestions.find { it.name.equals(roughParse(typed).name, ignoreCase = true) }
        if (exact != null) pick(exact) else add(ShoppingItemInput(text = typed))
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(
                "Add an item",
                text,
                Modifier.weight(1f),
                placeholder = "e.g. 2 l milk",
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                onDone = ::submit,
            )
            // The space above the box is its label's.
            OutlinedButton(
                { priority = nextPriority.getValue(priority) },
                Modifier.padding(top = 8.dp).heightIn(min = 48.dp).semantics { contentDescription = "Priority: ${priorityName(priority)}" },
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, if (priority == "urgent") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text(
                    priorityName(priority),
                    color = if (priority == "urgent") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledIconButton(::submit, Modifier.padding(top = 8.dp).size(48.dp)) { Icon(painterResource(Res.drawable.ic_plus), "Add") }
        }
        if (matches.suggestions.isNotEmpty()) {
            FlowRow(
                Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                matches.suggestions.forEach { s ->
                    s.variants.forEach { v -> SuggestionChip(s.name, matches.prefix, v) { pick(s, v) } }
                    SuggestionChip(s.name, matches.prefix, null) { pick(s) }
                }
            }
        }
    }
}

/** One tap-to-add suggestion: the name, and underneath it any note and tags it will be added with. */
@Composable
private fun SuggestionChip(name: String, prefix: String, variant: SuggestionVariant?, onPick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Surface(
        onPick,
        shape = MaterialTheme.shapes.large,
        color = if (variant != null) colours.surfaceContainer else colours.primaryContainer,
        border = BorderStroke(1.dp, colours.outlineVariant),
    ) {
        Row(
            Modifier.heightIn(min = 40.dp).widthIn(max = 224.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(Res.drawable.ic_plus), null, Modifier.size(14.dp), tint = colours.link)
            Column {
                Text(
                    "$prefix $name".trim(),
                    color = colours.link,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                )
                if (variant != null) {
                    Text(
                        (listOfNotNull(variant.note) + variant.tags.map { "#$it" }).joinToString(" · "),
                        color = colours.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
