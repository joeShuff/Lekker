package app.lekker.client.data

import app.lekker.client.AppScope
import app.lekker.client.offline.SavedFiles
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.compressImage
import io.github.vinceglb.filekit.exceptions.FileKitException
import io.ktor.http.ContentType
import kotlinx.coroutines.launch

/** The server keeps photos at this size too. */
private const val PHOTO_SIZE = 1600

/** Loads the server's photos and keeps them, and sends it new ones. The `Photo` component shows them. */
class Photos(private val api: LekkerApi, private val files: SavedFiles, private val scope: AppScope) {
    private var loader: ImageLoader? = null

    @OptIn(ExperimentalCoilApi::class)
    fun loader(context: PlatformContext): ImageLoader = loader
        ?: ImageLoader.Builder(context).components { add(KtorNetworkFetcherFactory(api.http)) }.crossfade(true).build().also { loader = it }

    fun request(context: PlatformContext, id: Long, thumbnail: Boolean): ImageRequest {
        val (url, cookie) = api.photo(id, thumbnail)
        return ImageRequest.Builder(context).data(url).httpHeaders(NetworkHeaders.Builder().set("Cookie", cookie).build()).build()
    }

    /** Forgets every photo, for when someone signs out. */
    fun clear() {
        loader?.memoryCache?.clear()
        val saved = loader?.diskCache
        scope.launch(files.background) { saved?.clear() }
    }

    /** Makes a photo from the phone ready for everyone's browser, the right way up, and uploads it. Returns its id. */
    suspend fun upload(file: PlatformFile): Long {
        val image = try {
            FileKit.compressImage(file, quality = 85, maxWidth = PHOTO_SIZE, maxHeight = PHOTO_SIZE)
        } catch (_: FileKitException) {
            throw ApiException("Couldn't read that photo")
        }
        return api.uploadPhoto(image, ContentType.Image.JPEG).id
    }
}
