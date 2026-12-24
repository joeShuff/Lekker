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

/** Which library ingredients a recipe uses, for finding recipes by what's at home. */
@Serializable
data class RecipeUses(
    val recipeId: Long,
    val needed: List<Long> = emptyList(),
    /** Only on optional lines, so the recipe works without them. */
    val optional: List<Long> = emptyList(),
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

/** A recipe's public link: the token goes in `/share/{token}`. Null when the recipe isn't shared. */
@Serializable
data class RecipeShare(
    val token: String? = null,
    val hasPassword: Boolean = false,
    val showNotes: Boolean = true,
    val showComments: Boolean = false,
    val allowPdf: Boolean = true,
)

/** Changes to a share. What's left out stays as it is, and an empty password removes it. */
@Serializable
data class RecipeShareInput(
    val password: String? = null,
    val showNotes: Boolean? = null,
    val showComments: Boolean? = null,
    val allowPdf: Boolean? = null,
)

@Serializable
data class SharePassword(val password: String)

/** What someone thought of the recipe one of the times they ate it, in words, photos or both. */
@Serializable
data class SharedComment(val date: String, val text: String? = null, val photoIds: List<Long> = emptyList())

/**
 * What anyone with a share link can see. A list of its own rather than a [RecipeDetail], so that a field added to
 * recipes stays private until it's added here. Leaves out who added the recipe, tags and anything about the household.
 */
@Serializable
data class SharedRecipe(
    val name: String,
    val description: String? = null,
    val servings: Int,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val totalMinutes: Int? = null,
    val sourceUrl: String? = null,
    val notes: String? = null,
    val photoIds: List<Long> = emptyList(),
    val ingredients: List<SharedIngredient> = emptyList(),
    val steps: List<RecipeStepDto> = emptyList(),
    /** Newest first. Null, like [notes], when the share doesn't show them. */
    val comments: List<SharedComment>? = null,
    /** Whether `/api/shared/{token}/pdf` works. */
    val allowPdf: Boolean,
    /** Amounts are shown in the units of the household that shared it. */
    val unitSystem: String,
)

@Serializable
data class SharedIngredient(
    val id: Long,
    /** Steps link to ingredients by this. */
    val ingredientId: Long,
    val name: String,
    val pluralName: String? = null,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val section: String? = null,
    val optional: Boolean = false,
)
