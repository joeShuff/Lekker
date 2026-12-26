package app.lekker.client.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_close
import app.lekker.client.resources.ic_image_plus
import app.lekker.client.ui.Action
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import org.jetbrains.compose.resources.painterResource

/** Opens the phone's photos, and hands over the ones that were picked. */
@Composable
fun rememberPhotoPicker(onPicked: (List<PlatformFile>) -> Unit): () -> Unit {
    val picked = rememberUpdatedState(onPicked)
    val launcher = rememberFilePickerLauncher(type = FileKitType.Image, mode = FileKitMode.Multiple()) { files ->
        if (!files.isNullOrEmpty()) picked.value(files)
    }
    return { launcher.launch() }
}

/**
 * Photos to keep, with a way to add and remove them. [upload] is busy while one is being sent.
 * With [onCover], the first one is the cover and tapping another puts that first.
 */
@Composable
fun PhotoStrip(
    photoIds: List<Long>,
    upload: Action,
    onPicked: (List<PlatformFile>) -> Unit,
    onRemoved: (Long) -> Unit,
    onCover: ((Long) -> Unit)? = null,
) {
    val pick = rememberPhotoPicker(onPicked)
    val square = Modifier.size(80.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        photoIds.forEachIndexed { index, id ->
            Box(square) {
                Photo(id, square.clip(MaterialTheme.shapes.medium), thumbnail = true)
                if (onCover != null) CoverLabel(index == 0, { onCover(id) }, Modifier.align(Alignment.BottomStart).padding(4.dp))
                Surface(
                    { onRemoved(id) },
                    Modifier.align(Alignment.TopEnd).semantics { contentDescription = "Remove photo" },
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Icon(painterResource(Res.drawable.ic_close), null, Modifier.size(24.dp))
                }
            }
        }
        Surface(
            pick,
            square,
            enabled = !upload.busy,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                if (upload.busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(Res.drawable.ic_image_plus), null, Modifier.size(20.dp))
                }
                Text(if (upload.busy) "Uploading…" else "Add photo", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    ErrorText(upload.error)
}

@Composable
private fun CoverLabel(isCover: Boolean, onCover: () -> Unit, modifier: Modifier) {
    Surface(
        onCover,
        modifier,
        enabled = !isCover,
        shape = MaterialTheme.shapes.extraSmall,
        color = if (isCover) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Text(if (isCover) "Cover" else "Make cover", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}
