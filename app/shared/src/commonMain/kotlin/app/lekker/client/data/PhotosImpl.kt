package app.lekker.client.data

import app.lekker.client.domain.AppScope
import app.lekker.client.domain.Photos
import app.lekker.client.domain.ServerPhoto
import app.lekker.client.offline.data.SavedFiles
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.intercept.Interceptor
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

/** Loads the server's photos and keeps them, and sends it new ones. */
class PhotosImpl(private val api: LekkerApi, private val files: SavedFiles, private val scope: AppScope) : Photos {
    private var loader: ImageLoader? = null

    /** Shows a [ServerPhoto], like any other picture. The `Photo` component does. */
    @OptIn(ExperimentalCoilApi::class)
    fun loader(context: PlatformContext): ImageLoader = loader ?: ImageLoader.Builder(context)
        .components {
            add(Interceptor { chain -> chain.withRequest(addressed(chain.request)).proceed() })
            add(KtorNetworkFetcherFactory(api.http))
        }
        .crossfade(true).build().also { loader = it }

    /** With where the photo is, and the session that lets us see it. */
    private fun addressed(request: ImageRequest): ImageRequest {
        val photo = request.data as? ServerPhoto ?: return request
        val (url, cookie) = api.photo(photo.id, photo.thumbnail)
        return request.newBuilder().data(url).httpHeaders(NetworkHeaders.Builder().set("Cookie", cookie).build()).build()
    }

    override fun clear() {
        loader?.memoryCache?.clear()
        val saved = loader?.diskCache
        scope.launch(files.background) { saved?.clear() }
    }

    override suspend fun upload(file: PlatformFile): Long {
        val image = try {
            FileKit.compressImage(file, quality = 85, maxWidth = PHOTO_SIZE, maxHeight = PHOTO_SIZE)
        } catch (_: FileKitException) {
            throw ApiException("Couldn't read that photo")
        }
        return api.uploadPhoto(image, ContentType.Image.JPEG).id
    }
}
