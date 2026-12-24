package app.lekker.recipes

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object Recipes : LongIdTable("recipes") {
    val householdId = long("household_id")
    val name = text("name")
    val description = text("description").nullable()
    val servings = integer("servings")
    val prepMinutes = integer("prep_minutes").nullable()
    val cookMinutes = integer("cook_minutes").nullable()
    val sourceUrl = text("source_url").nullable()
    val notes = text("notes").nullable()
    val createdBy = long("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val updatedAt = timestampWithTimeZone("updated_at")
}

object RecipeTags : Table("recipe_tags") {
    val recipeId = long("recipe_id")
    val tag = text("tag")
    override val primaryKey = PrimaryKey(recipeId, tag)
}

object RecipePhotos : Table("recipe_photos") {
    val recipeId = long("recipe_id")
    val photoId = long("photo_id")
    val position = integer("position")
    override val primaryKey = PrimaryKey(recipeId, photoId)
}

object RecipeSteps : LongIdTable("recipe_steps") {
    val recipeId = long("recipe_id")
    val position = integer("position")
    val text = text("text")
    val minutes = integer("minutes").nullable()
    val photoId = long("photo_id").nullable()
}

object RecipeIngredients : LongIdTable("recipe_ingredients") {
    val recipeId = long("recipe_id")
    val position = integer("position")
    val ingredientId = long("ingredient_id")
    val amount = double("amount").nullable()
    val unit = text("unit").nullable()
    val note = text("note").nullable()
    val section = text("section").nullable()
    val optional = bool("optional")
    val madeFromRecipeId = long("made_from_recipe_id").nullable()
    val madeFromServings = double("made_from_servings").nullable()
}

object RecipeShares : Table("recipe_shares") {
    val recipeId = long("recipe_id")
    val token = text("token")
    val passwordHash = text("password_hash").nullable()
    val accessKey = text("access_key").nullable()
    val showNotes = bool("show_notes")
    val showComments = bool("show_comments")
    val allowPdf = bool("allow_pdf")
    val createdBy = long("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(recipeId)
}
