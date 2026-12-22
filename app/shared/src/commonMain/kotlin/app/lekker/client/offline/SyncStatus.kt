package app.lekker.client.offline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lekker.client.LocalLekker
import app.lekker.client.data.LocalCache
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_alert
import app.lekker.client.resources.ic_cloud_off
import app.lekker.client.resources.ic_refresh
import app.lekker.client.ui.components.LinkButton
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/** Above the tabs while there's no connection, while changes haven't been saved yet, and when one couldn't be. */
@Composable
fun SyncStatus() {
    val lekker = LocalLekker.current
    val owner = LocalCache.current.owner
    val waiting = lekker.outbox.waiting(owner).size
    val failed = lekker.outbox.failed(owner)
    val offline = lasting(!lekker.api.reachable)
    val slow = lasting(lekker.api.reachable && waiting > 0)

    if (failed.isNotEmpty()) FailedChanges(failed) { lekker.outbox.dismissFailed(owner) }
    if (offline || slow) {
        Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(if (offline) Res.drawable.ic_cloud_off else Res.drawable.ic_refresh), null, Modifier.size(16.dp))
                Text(
                    when {
                        !offline -> "Saving ${changes(waiting)}…"
                        waiting > 0 -> "Offline. ${changes(waiting)} waiting to sync."
                        else -> "Offline. You can carry on, and changes will sync later."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun FailedChanges(failed: List<Failed>, onDismiss: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(Res.drawable.ic_alert), null, Modifier.padding(top = 12.dp).size(16.dp))
            Column(
                Modifier.weight(1f).padding(vertical = 10.dp).heightIn(max = 120.dp).verticalScroll(rememberScrollState())
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                val small = MaterialTheme.typography.bodySmall
                Text("${changes(failed.size)} couldn't be saved", style = small, fontWeight = FontWeight.SemiBold)
                failed.forEach { Text("${it.label}: ${it.reason}", style = small) }
            }
            LinkButton("OK", onDismiss, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

private fun changes(count: Int) = if (count == 1) "1 change" else "$count changes"

/** True once [value] has been true for a while, so short blips don't flash up. */
@Composable
private fun lasting(value: Boolean): Boolean {
    var lasting by remember { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (value) delay(1_500)
        lasting = value
    }
    return value && lasting
}
