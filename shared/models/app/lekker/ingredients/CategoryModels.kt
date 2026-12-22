package app.lekker.ingredients

import kotlinx.serialization.Serializable

@Serializable
data class CategoryDto(val id: Long, val name: String, val position: Int)

@Serializable
data class CategoryInput(val name: String)

@Serializable
data class CategoryOrder(val ids: List<Long>)
