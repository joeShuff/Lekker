package app.lekker.client.shopping.ui

import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.shopping.domain.matchSuggestions
import app.lekker.client.shopping.domain.roughParse
import app.lekker.client.ui.components.string
import app.lekker.client.ui.textField
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.Suggestion
import app.lekker.shopping.SuggestionVariant

/** Tapping the priority button goes round these. */
private val nextPriority = mapOf("normal" to "urgent", "urgent" to "optional", "optional" to "normal")

/** What's being typed in the box at the top of the shopping page. Part of [ShoppingViewModel]. */
class NewItem(saved: SavedStateHandle, private val suggestions: () -> List<Suggestion>, private val add: (ShoppingItemInput) -> Unit) {
    val text = saved.textField("newItem")

    var priority by saved.saveable { mutableStateOf("normal") }
        private set

    val matches by derivedStateOf { matchSuggestions(suggestions(), text.string) }

    fun changePriority() {
        priority = nextPriority.getValue(priority)
    }

    /** Adds a suggestion. Without a variant it goes on bare: no note, no tags, even if it had them last time. */
    fun pick(suggestion: Suggestion, variant: SuggestionVariant? = null) {
        val item = ShoppingItemInput(ingredientId = suggestion.ingredientId, note = variant?.note, tags = variant?.tags.orEmpty())
        val prefix = matches.prefix
        send(if (prefix.isEmpty()) item.copy(name = suggestion.name) else item.copy(text = "$prefix ${suggestion.name}"))
    }

    /** Adds what was typed, as the suggestion with that name if there is one. */
    fun submit() {
        val typed = text.string.trim()
        if (typed.isEmpty()) return
        val exact = matches.suggestions.find { it.name.equals(roughParse(typed).name, ignoreCase = true) }
        if (exact != null) pick(exact) else send(ShoppingItemInput(text = typed))
    }

    private fun send(input: ShoppingItemInput) {
        add(input.copy(priority = priority))
        text.clearText()
        priority = "normal"
    }
}
