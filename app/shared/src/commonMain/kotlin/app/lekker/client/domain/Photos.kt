package app.lekker.client.domain

import io.github.vinceglb.filekit.PlatformFile

/** A photo on the server, small if it's only a [thumbnail]. An `ImageLoader` can show it. */
data class ServerPhoto(val id: Long, val thumbnail: Boolean = false)

/** The photos of recipes and meals. */
interface Photos {
    /** Makes a photo from the phone ready for everyone's browser, the right way up, and uploads it. Returns its id. */
    suspend fun upload(file: PlatformFile): Long

    /** Forgets every photo, for when someone signs out. */
    fun clear()
}
