package app.lekker.client.data

import app.lekker.client.domain.ServerPhoto
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.intercept.Interceptor
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade

/** Loads the server's photos and keeps them. */
class PhotoLoading(private val api: LekkerApi) {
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
}
