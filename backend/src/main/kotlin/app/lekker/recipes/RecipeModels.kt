package app.lekker.recipes

import kotlinx.serialization.Serializable

@Serializable
data class RecipeSummary(
    val id: Long,
    val name: String,
    val description: String? = null,
    val coverPhotoId: Long? = null,
    val servings: Int,
    val totalMinutes: Int? = null,
    val tags: List<String> = emptyList(),
    val updatedAt: String,
)

@Serializable
data class RecipeIngredientDto(
    val id: Long,
    val ingredientId: Long,
    val name: String,
    val pluralName: String? = null,
    val categoryId: Long? = null,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val section: String? = null,
    val optional: Boolean = false,
)

@Serializable
data class RecipeStepDto(val id: Long, val text: String, val minutes: Int? = null, val photoId: Long? = null)

@Serializable
data class RecipeDetail(
    val id: Long,
    val name: String,
    val description: String? = null,
    val servings: Int,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val totalMinutes: Int? = null,
    val sourceUrl: String? = null,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    val photoIds: List<Long> = emptyList(),
    val ingredients: List<RecipeIngredientDto> = emptyList(),
    val steps: List<RecipeStepDto> = emptyList(),
    val createdBy: String? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class RecipeIngredientInput(
    /** Link to a library ingredient. If missing, [name] is looked up or added to the library. */
    val ingredientId: Long? = null,
    val name: String? = null,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val section: String? = null,
    val optional: Boolean = false,
)

@Serializable
data class RecipeStepInput(val text: String, val minutes: Int? = null, val photoId: Long? = null)

@Serializable
data class RecipeInput(
    val name: String,
    val description: String? = null,
    val servings: Int = 4,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val sourceUrl: String? = null,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    val photoIds: List<Long> = emptyList(),
    val ingredients: List<RecipeIngredientInput> = emptyList(),
    val steps: List<RecipeStepInput> = emptyList(),
)

@Serializable
data class TagCount(val tag: String, val count: Int)
