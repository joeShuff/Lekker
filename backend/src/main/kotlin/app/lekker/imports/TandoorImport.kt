package app.lekker.imports

import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.findIngredientByName
import app.lekker.photos.PhotoService
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeStepInput
import app.lekker.recipes.Recipes
import app.lekker.recipes.saveRecipe
import app.lekker.units.Units
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

@Serializable
data class ImportFailure(val name: String, val error: String)

@Serializable
data class ImportResult(
    val imported: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    val failed: List<ImportFailure> = emptyList(),
    /** Tandoor units Lekker doesn't know. They're kept in the ingredient note. */
    val unknownUnits: List<String> = emptyList(),
    val recipeIds: List<Long> = emptyList(),
)

/** One recipe from a Tandoor export: its recipe.json and its image, if any. */
data class TandoorEntry(val label: String, val json: String, val image: ByteArray?, val imageType: String?)

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

private fun JsonElement?.obj() = this as? JsonObject
private fun JsonElement?.arr() = (this as? JsonArray) ?: JsonArray(emptyList())
private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { this !is JsonNull }?.contentOrNull?.trim()?.ifEmpty { null }
private fun JsonElement?.num() = (this as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.replace(',', '.')?.toDoubleOrNull() }
private fun JsonElement?.int() = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.num()?.toInt() }
private fun JsonElement?.bool() = (this as? JsonPrimitive)?.booleanOrNull ?: false

object TandoorImport {
    /**
     * Reads a Tandoor "Default" export: a zip of `<id>.zip` files, each holding recipe.json and
     * image.*. A single recipe zip or a bare recipe.json also work.
     */
    fun readEntries(file: File): List<TandoorEntry> {
        val head = file.inputStream().use { it.readNBytes(4) }
        val isZip = head.size == 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
        if (!isZip) return listOf(TandoorEntry(file.name, file.readText(), null, null))
        ZipFile(file).use { zip ->
            val entries = zip.entries().toList().filter { !it.isDirectory }
            val nested = entries.filter { it.name.endsWith(".zip", ignoreCase = true) }
            if (nested.isNotEmpty()) {
                return nested.mapNotNull { e -> readRecipeZip(e.name, zip.getInputStream(e).readBytes()) }
            }
            return listOfNotNull(readRecipeZip(file.name, file.readBytes()))
        }
    }

    private fun readRecipeZip(label: String, bytes: ByteArray): TandoorEntry? {
        var json: String? = null
        var image: ByteArray? = null
        var imageType: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                when {
                    name == "recipe.json" -> json = z.readBytes().decodeToString()
                    name.startsWith("image") && image == null -> {
                        image = z.readBytes()
                        imageType = "image/" + name.substringAfterLast('.', "jpeg").lowercase().replace("jpg", "jpeg")
                    }
                }
            }
        }
        return json?.let { TandoorEntry(label, it, image, imageType) }
    }

    /** Turns a Tandoor recipe.json into a Lekker recipe. Unknown units are collected in [unknownUnits]. */
    fun toInput(json: String, unknownUnits: MutableSet<String>, categories: MutableMap<String, String?>): RecipeInput {
        val r = lenient.parseToJsonElement(json).obj() ?: error("recipe.json isn't an object")
        val name = r["name"].str() ?: error("Recipe has no name")
        val steps = r["steps"].arr().mapNotNull { it.obj() }.sortedBy { it["order"].int() ?: 0 }
        val ingredients = mutableListOf<RecipeIngredientInput>()
        val stepInputs = mutableListOf<RecipeStepInput>()
        val multipleSteps = steps.count { s -> s["ingredients"].arr().isNotEmpty() } > 1

        for (step in steps) {
            val stepName = step["name"].str()
            var section: String? = if (multipleSteps) stepName else null
            val sorted = step["ingredients"].arr().mapNotNull { it.obj() }.sortedBy { it["order"].int() ?: 0 }
            for (ing in sorted) {
                val food = ing["food"].obj()
                val foodName = food?.get("name").str()
                if (ing["is_header"].bool()) {
                    section = ing["note"].str() ?: foodName ?: section
                    continue
                }
                if (foodName == null) continue
                val unitName = ing["unit"].obj()?.get("name").str()
                val unitHasPlural = ing["unit"].obj()?.get("plural_name").str() != null
                val amount = ing["amount"].num()?.takeIf { it > 0 && !ing["no_amount"].bool() }
                val clean = TandoorCleanup.clean(amount, unitName, foodName, ing["note"].str(), unitHasPlural)
                if (unitName != null && unitHasPlural && clean.unit == null && TandoorCleanup.unit(unitName) == null) unknownUnits += unitName
                val key = clean.name.lowercase()
                food?.get("supermarket_category").obj()?.get("name").str()?.let { categories.putIfAbsent(key, it) }
                if (clean.name == foodName.trim()) {
                    food?.get("plural_name").str()?.let { categories.putIfAbsent("plural:$key", it) }
                }
                ingredients += RecipeIngredientInput(name = clean.name, amount = clean.amount, unit = clean.unit, note = clean.note, section = section)
            }
            val text = listOfNotNull(
                stepName?.takeIf { !multipleSteps && steps.size > 1 }?.let { "**$it**" },
                step["instruction"].str(),
            ).joinToString("\n")
            if (step["instruction"].str() != null) {
                stepInputs += RecipeStepInput(text = text, minutes = step["time"].int()?.takeIf { it > 0 })
            }
        }
        val servings = r["servings"].int()?.takeIf { it in 1..1000 } ?: 4
        return RecipeInput(
            name = name,
            description = r["description"].str(),
            servings = servings,
            prepMinutes = r["working_time"].int()?.takeIf { it > 0 },
            cookMinutes = r["waiting_time"].int()?.takeIf { it > 0 },
            sourceUrl = r["source_url"].str()?.takeIf { it.startsWith("http") },
            notes = r["servings_text"].str()?.let { "Serves: $it" },
            tags = r["keywords"].arr().mapNotNull { it.obj()?.get("name").str() },
            ingredients = ingredients,
            steps = stepInputs,
        )
    }

    /** Gives new ingredients the plural and aisle Tandoor had for them. */
    fun JdbcTransaction.applyFoodDetails(householdId: Long, details: Map<String, String?>) {
        val cats = Categories.selectAll().where { Categories.householdId eq householdId }
            .associate { it[Categories.name].lowercase() to it[Categories.id].value }.toMutableMap()
        for ((key, value) in details) {
            if (value == null) continue
            val isPlural = key.startsWith("plural:")
            val food = key.removePrefix("plural:")
            val id = findIngredientByName(householdId, food) ?: continue
            val row = Ingredients.selectAll().where { Ingredients.id eq id }.single()
            if (isPlural) {
                if (row[Ingredients.pluralName] == null) Ingredients.update({ Ingredients.id eq id }) { it[pluralName] = value }
            } else if (row[Ingredients.categoryId] == null) {
                val catId = cats[value.lowercase()] ?: matchAisle(value, cats) ?: cats.getOrPut(value.lowercase()) {
                    val next = Categories.select(Categories.position.max()).where { Categories.householdId eq householdId }
                        .single()[Categories.position.max()]?.plus(1) ?: 0
                    Categories.insertAndGetId {
                        it[Categories.householdId] = householdId
                        it[name] = value
                        it[position] = next
                    }.value
                }
                Ingredients.update({ Ingredients.id eq id }) { it[categoryId] = catId }
            }
        }
    }

    /** Tandoor's supermarket categories, matched to Lekker's default aisles so imports don't add near-duplicates. */
    private val aisleAliases = mapOf(
        "produce" to "Fruit & veg", "fresh produce" to "Fruit & veg", "fruit" to "Fruit & veg", "vegetables" to "Fruit & veg",
        "veg" to "Fruit & veg", "fruit and vegetables" to "Fruit & veg", "herbs and spices" to "Herbs & spices",
        "spices" to "Herbs & spices", "herbs" to "Herbs & spices", "dairy" to "Dairy & eggs", "cheese" to "Dairy & eggs",
        "eggs" to "Dairy & eggs", "refrigerated" to "Chilled", "fridge" to "Chilled", "meat" to "Meat & fish",
        "fish" to "Meat & fish", "seafood" to "Meat & fish", "poultry" to "Meat & fish", "bread" to "Bakery",
        "bakery" to "Bakery", "frozen" to "Frozen", "freezer" to "Frozen", "juices" to "Drinks", "alcohol" to "Drinks",
        "beverages" to "Drinks", "drinks" to "Drinks", "snacks" to "Snacks", "sweets" to "Snacks", "household" to "Household",
        "cleaning" to "Household", "oil and vinegar" to "Cupboard", "baking" to "Cupboard", "condiments and sauces" to "Cupboard",
        "condiments" to "Cupboard", "sauces" to "Cupboard", "canned" to "Cupboard", "tins" to "Cupboard",
        "canned goods" to "Cupboard", "dry goods" to "Cupboard", "pasta" to "Cupboard", "rice" to "Cupboard",
        "noodles" to "Cupboard", "sweet spreads" to "Cupboard", "savory spreads" to "Cupboard", "savoury spreads" to "Cupboard",
        "spreads" to "Cupboard", "cereal" to "Cupboard", "pantry" to "Cupboard",
    )

    fun matchAisle(tandoorName: String, aisles: Map<String, Long>): Long? {
        val key = tandoorName.trim().lowercase()
        val normalised = key.replace(" and ", " & ")
        return aisles[normalised] ?: aisleAliases[key]?.let { aisles[it.lowercase()] }
    }

    fun JdbcTransaction.recipeExists(householdId: Long, name: String) =
        Recipes.select(Recipes.id).where { (Recipes.householdId eq householdId) and (Recipes.name.lowerCase() eq name.trim().lowercase()) }.any()
}

/** Imports every recipe in a Tandoor export, skipping names the household already has. */
suspend fun importTandoor(
    householdId: Long,
    userId: Long,
    file: File,
    photos: PhotoService,
    tx: suspend (JdbcTransaction.() -> Unit) -> Unit,
): ImportResult {
    val entries = TandoorImport.readEntries(file)
    val imported = mutableListOf<String>()
    val skipped = mutableListOf<String>()
    val failed = mutableListOf<ImportFailure>()
    val unknown = sortedSetOf<String>(String.CASE_INSENSITIVE_ORDER)
    val ids = mutableListOf<Long>()
    for (entry in entries) {
        val details = mutableMapOf<String, String?>()
        val input = runCatching { TandoorImport.toInput(entry.json, unknown, details) }.getOrElse {
            failed += ImportFailure(entry.label, it.message ?: "Couldn't read it")
            continue
        }
        try {
            var exists = false
            tx { exists = with(TandoorImport) { recipeExists(householdId, input.name) } }
            if (exists) {
                skipped += input.name
                continue
            }
            val photoId = entry.image?.let { runCatching { photos.save(householdId, userId, it, entry.imageType) }.getOrNull() }
            tx {
                val id = saveRecipe(householdId, userId, input.copy(photoIds = listOfNotNull(photoId)))
                with(TandoorImport) { applyFoodDetails(householdId, details) }
                ids += id
            }
            imported += input.name
        } catch (e: Exception) {
            failed += ImportFailure(input.name, e.message ?: "Couldn't save it")
        }
    }
    return ImportResult(imported, skipped, failed, unknown.toList(), ids)
}

