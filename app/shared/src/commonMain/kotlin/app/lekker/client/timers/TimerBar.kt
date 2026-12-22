package app.lekker.client.timers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.lekker.client.LocalLekker
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_bell
import app.lekker.client.resources.ic_close
import app.lekker.client.resources.ic_pause
import app.lekker.client.resources.ic_play
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.RecipeRoute
import app.lekker.client.ui.components.LinkButton
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/** Running timers, above the tabs on every page. The phone does the ringing, see [Alarms]. */
@Composable
fun TimerBar() {
    val timers = LocalLekker.current.timers
    val all by timers.all.collectAsStateWithLifecycle()
    if (all.isEmpty()) return

    val access = rememberAlarmAccess()
    var now by remember { mutableLongStateOf(nowMs()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = nowMs()
                delay(250)
            }
        }
    }
    LaunchedEffect(access.trouble) { timers.renewAlarms() }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 8.dp) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            // Three fit. The rest scroll. Whatever needs attention first goes on top.
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                all.sortedBy { it.msLeft(now) }.forEach { TimerRow(it, now) }
            }
            access.trouble?.let { TroubleNote(it, access::openSettings) }
        }
    }
}

@Composable
private fun TimerRow(timer: KitchenTimer, now: Long) {
    val timers = LocalLekker.current.timers
    val navigator = LocalNavigator.current
    val finished = timer.isFinished(now)
    val paused = timer.endsAt == null
    Surface(color = if (finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .clickable(onClickLabel = "Open recipe") { navigator.open(RecipeRoute(timer.recipeId, timer.step)) }
                    .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (finished) {
                    Icon(painterResource(Res.drawable.ic_bell), null, Modifier.size(20.dp))
                    Text("Time's up", Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, fontWeight = FontWeight.SemiBold)
                } else {
                    Text(
                        clock(timer.msLeft(now)),
                        Modifier.alpha(if (paused) 0.5f else 1f),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    )
                }
                Column {
                    Text(
                        "Step ${timer.step} · ${timer.recipeName}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "${formatSeconds(timer.seconds)}: ${timer.text}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            IconButton({ timers.addMinute(timer.id) }) {
                Text(
                    "+1",
                    Modifier.semantics { contentDescription = "Add a minute" },
                    color = LocalContentColor.current,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (!finished) {
                IconButton({ if (paused) timers.resume(timer.id) else timers.pause(timer.id) }) {
                    Icon(
                        painterResource(if (paused) Res.drawable.ic_play else Res.drawable.ic_pause),
                        if (paused) "Resume timer" else "Pause timer",
                        Modifier.size(20.dp),
                    )
                }
            }
            IconButton({ timers.remove(timer.id) }) {
                Icon(painterResource(Res.drawable.ic_close), if (finished) "Stop alarm" else "Cancel timer", Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun TroubleNote(trouble: AlarmTrouble, onFix: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (trouble) {
                AlarmTrouble.Silent -> "Timers can't ring while notifications are off."
                AlarmTrouble.Late -> "Timers may ring a few minutes late until Lekker may set alarms."
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinkButton("Allow", onFix)
    }
}
