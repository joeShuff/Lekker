package app.lekker.client.data

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade

/** Loads the server's photos and keeps them. The `Photo` component shows them. */
class Photos(private val api: LekkerApi) {
    private var loader: ImageLoader? = null

    @OptIn(ExperimentalCoilApi::class)
    fun loader(context: PlatformContext): ImageLoader = loader
        ?: ImageLoader.Builder(context).components { add(KtorNetworkFetcherFactory(api.http)) }.crossfade(true).build().also { loader = it }

    fun request(context: PlatformContext, id: Long, thumbnail: Boolean): ImageRequest {
        val (url, cookie) = api.photo(id, thumbnail)
        return ImageRequest.Builder(context).data(url).httpHeaders(NetworkHeaders.Builder().set("Cookie", cookie).build()).build()
    }
}
