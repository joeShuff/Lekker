package app.lekker.client.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_down
import app.lekker.client.resources.ic_up
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Ways to finish what's being [typed]: those starting with it first. Nothing once it's one of them. */
@Composable
fun Suggestions(options: List<String>, typed: String, onPick: (String) -> Unit) {
    val text = typed.trim()
    if (text.isEmpty() || options.any { it.equals(text, ignoreCase = true) }) return
    Chips(options.filter { it.contains(text, ignoreCase = true) }.sortedBy { !it.startsWith(text, ignoreCase = true) }.take(8), onPick)
}

/** Words to tap, in a row that scrolls sideways. */
@Composable
fun Chips(options: List<String>, onPick: (String) -> Unit) {
    if (options.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { SuggestionChip({ onPick(it) }, { Text(it) }) }
    }
}

/** Moves something in a list up or down a place. */
@Composable
fun MoveButtons(index: Int, last: Int, onMove: (to: Int) -> Unit) {
    Row {
        MoveButton(Res.drawable.ic_up, "Move up", enabled = index > 0) { onMove(index - 1) }
        MoveButton(Res.drawable.ic_down, "Move down", enabled = index < last) { onMove(index + 1) }
    }
}

@Composable
private fun MoveButton(icon: DrawableResource, label: String, enabled: Boolean, onClick: () -> Unit) =
    IconButton(onClick, Modifier.width(40.dp), enabled = enabled) { Icon(painterResource(icon), label, Modifier.size(18.dp)) }

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
