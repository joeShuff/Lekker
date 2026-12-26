package app.lekker.photos

import kotlinx.serialization.Serializable

@Serializable
data class PhotoDto(val id: Long, val url: String)
