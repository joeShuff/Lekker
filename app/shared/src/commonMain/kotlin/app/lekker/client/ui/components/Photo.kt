package app.lekker.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.lekker.client.LocalLekker
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_image_off
import app.lekker.client.resources.ic_utensils
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import org.jetbrains.compose.resources.painterResource

/** A photo from the server, or a placeholder when there isn't one. Give it a size. */
@Composable
fun Photo(id: Long?, modifier: Modifier = Modifier, thumbnail: Boolean = false, description: String? = null, scale: ContentScale = ContentScale.Crop) {
    var failed by remember(id) { mutableStateOf(false) }
    Box(modifier.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        if (id == null || failed) {
            Icon(
                painterResource(if (failed) Res.drawable.ic_image_off else Res.drawable.ic_utensils),
                description,
                Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            )
        } else {
            val lekker = LocalLekker.current
            val context = LocalPlatformContext.current
            val request = remember(id, thumbnail) {
                val (url, cookie) = lekker.api.photo(id, thumbnail)
                ImageRequest.Builder(context).data(url).httpHeaders(NetworkHeaders.Builder().set("Cookie", cookie).build()).build()
            }
            AsyncImage(
                request,
                description,
                lekker.images(context),
                Modifier.fillMaxSize(),
                onError = { failed = true },
                contentScale = scale,
            )
        }
    }
}

/** One photo as big as the screen allows. Tap to close. */
@Composable
fun PhotoViewer(id: Long, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Photo(
            id,
            Modifier.fillMaxSize().clickable(onClickLabel = "Close", onClick = onClose),
            description = "Photo",
            scale = ContentScale.Fit,
        )
    }
}
