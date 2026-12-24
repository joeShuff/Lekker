package app.lekker.client.timers.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekker.client.timers.domain.formatSeconds
import app.lekker.client.timers.domain.rangeStep
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.Sheet
import kotlin.math.roundToInt

/** Asks how long to set for a step that says "10 to 15 minutes". Starts at the low end, so it's easy to check early. */
@Composable
fun TimerRangeSheet(low: Int, high: Int, onClose: () -> Unit, onStart: (seconds: Int) -> Unit) {
    val slider = rememberSliderState(low.toFloat(), trackRange = low.toFloat()..high.toFloat())
    // Dots for every stop would run together on a long range, so it snaps without them.
    val step = rangeStep(low, high)
    val seconds = low + ((slider.value - low) / step).roundToInt() * step
    Sheet("How long?", onClose) {
        Text(
            formatSeconds(seconds),
            Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(seconds == low, { slider.value = low.toFloat() }, { Text(formatSeconds(low)) })
            Slider(
                slider,
                { slider.value = it },
                Modifier.weight(1f).semantics {
                    contentDescription = "Timer length"
                    stateDescription = formatSeconds(seconds)
                },
            )
            FilterChip(seconds == high, { slider.value = high.toFloat() }, { Text(formatSeconds(high)) })
        }
        PrimaryButton("Start timer", { onStart(seconds) }, Modifier.fillMaxWidth())
    }
}
