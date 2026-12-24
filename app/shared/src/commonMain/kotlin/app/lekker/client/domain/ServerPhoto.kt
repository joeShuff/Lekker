package app.lekker.client.domain

/** A photo on the server, small if it's only a [thumbnail]. An `ImageLoader` can show it. */
data class ServerPhoto(val id: Long, val thumbnail: Boolean = false)
