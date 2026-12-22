package app.lekker.ingredients

import kotlinx.serialization.Serializable

@Serializable
data class CategoryDto(val id: Long, val name: String, val position: Int)

@Serializable
data class IngredientDto(
    val id: Long,
    val name: String,
    val pluralName: String? = null,
    val categoryId: Long? = null,
    val categoryName: String? = null,
    val defaultUnit: String? = null,
    val notes: String? = null,
    /** Kept in bulk at home: when a recipe adds it to a list, it's checked before it's bought. */
    val bulkStored: Boolean = false,
    val usageCount: Int = 0,
)

@Serializable
data class IngredientInput(
    val name: String,
    val pluralName: String? = null,
    val categoryId: Long? = null,
    val defaultUnit: String? = null,
    val notes: String? = null,
    /** Left as it is when missing. */
    val bulkStored: Boolean? = null,
)

@Serializable
data class CategoryInput(val name: String)

@Serializable
data class CategoryOrder(val ids: List<Long>)

@Serializable
data class ParseRequest(val lines: List<String>)

@Serializable
data class ParsedLineDto(val amount: Double?, val unit: String?, val name: String, val note: String?, val ingredientId: Long?)

@Serializable
data class MergeRequest(val intoId: Long)
