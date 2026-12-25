package app.lekker.imports.providers.tandoor

import app.lekker.core.MAX_TEXT
import app.lekker.imports.ImportProblem
import app.lekker.imports.IngredientHint
import app.lekker.imports.readUpTo
import app.lekker.units.IngredientLineParser
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeStepInput
import app.lekker.units.Units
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
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** One recipe from a Tandoor export: its recipe.json and its image, if any. */
data class TandoorEntry(val label: String, val json: String, val image: ByteArray?, val imageType: String?)

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun JsonElement?.obj() = this as? JsonObject
internal fun JsonElement?.arr() = (this as? JsonArray) ?: JsonArray(emptyList())
internal fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { this !is JsonNull }?.contentOrNull?.trim()?.ifEmpty { null }
internal fun JsonElement?.num() = (this as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.replace(',', '.')?.toDoubleOrNull() }
internal fun JsonElement?.int() = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.num()?.toInt() }
internal fun JsonElement?.bool() = (this as? JsonPrimitive)?.booleanOrNull ?: false

object TandoorExport {
    /**
     * Reads a Tandoor "Default" export: a zip of `<id>.zip` files, each holding recipe.json and
     * image.*. A single recipe zip or a bare recipe.json also work. Recipes are read one at a
     * time, so a big export never sits in memory whole.
     */
    fun readEntries(file: File, each: (index: Int, total: Int, entry: TandoorEntry) -> Unit) {
        val head = file.inputStream().use { it.readNBytes(4) }
        val isZip = head.size == 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
        if (!isZip) return each(0, 1, TandoorEntry(file.name, file.inputStream().use { it.readJson() }, null, null))
        ZipFile(file).use { zip ->
            val nested = zip.entries().toList().filter { !it.isDirectory && it.name.endsWith(".zip", ignoreCase = true) }
            if (nested.isEmpty()) {
                file.inputStream().use { readRecipeZip(file.name, it) }?.let { each(0, 1, it) }
                return
            }
            nested.forEachIndexed { i, e ->
                val entry = zip.getInputStream(e).use { readRecipeZip(e.name, it) }
                    ?: TandoorEntry(e.name, "", null, null)
                each(i, nested.size, entry)
            }
        }
    }

    private fun readRecipeZip(label: String, file: InputStream): TandoorEntry? {
        var json: String? = null
        var image: ByteArray? = null
        var imageType: String? = null
        ZipInputStream(file.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                when {
                    name == "recipe.json" -> json = z.readJson()
                    name.startsWith("image") && image == null -> {
                        image = z.readUpTo(MAX_IMAGE)
                        imageType = "image/" + name.substringAfterLast('.', "jpeg").lowercase().replace("jpg", "jpeg")
                    }
                }
            }
        }
        return json?.let { TandoorEntry(label, it, image, imageType) }
    }

    /** A recipe.json. Zip files can unpack to a thousand times their size, so what comes out is what's limited. */
    private fun InputStream.readJson(): String =
        readUpTo(MAX_JSON)?.decodeToString() ?: throw ImportProblem("There's a recipe in that file that's too big to be one")

    private const val MAX_JSON = 5 * 1024 * 1024
    private const val MAX_IMAGE = 20 * 1024 * 1024

    /** Turns a Tandoor recipe.json into a Lekker recipe. Unknown units are collected in [unknownUnits], aisles and plurals in [hints]. */
    fun toInput(json: String, unknownUnits: MutableSet<String>, hints: MutableList<IngredientHint>): RecipeInput {
        val r = lenient.parseToJsonElement(json).obj() ?: error("recipe.json isn't an object")
        val name = r["name"].str() ?: error("Recipe has no name")
        val steps = r["steps"].arr().mapNotNull { it.obj() }.sortedBy { it["order"].int() ?: 0 }
        val ingredients = mutableListOf<RecipeIngredientInput>()
        val stepInputs = mutableListOf<RecipeStepInput>()
        val multipleSteps = steps.count { s -> s["ingredients"].arr().isNotEmpty() } > 1

        for (step in steps) {
            val stepNames = mutableListOf<String>()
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
                val aisle = food?.get("supermarket_category").obj()?.get("name").str()
                // Tandoor's plural is for its own food name, so only use it when the name came through unchanged.
                val plural = food?.get("plural_name").str()?.takeIf { clean.name == foodName.trim() }
                if (aisle != null || plural != null) hints += IngredientHint(clean.name, plural, aisle)
                ingredients += RecipeIngredientInput(name = clean.name, amount = clean.amount, unit = clean.unit, note = clean.note, section = section)
                stepNames += clean.name
            }
            // Tandoor ties ingredients to steps. When a recipe uses that (more than one step has
            // ingredients), link each one where its step mentions it, so step amounts scale.
            val instruction = step["instruction"].str()?.let { if (multipleSteps && it.length <= MAX_TEXT) linkMentions(it, stepNames) else it }
            val text = listOfNotNull(
                stepName?.takeIf { !multipleSteps && steps.size > 1 }?.let { "**$it**" },
                instruction,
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

    /**
     * Wraps the first mention of each ingredient in [text] as a written step link (`{{Name}}`),
     * which saving turns into a stored link. Matches the whole name, then shorter starts of it,
     * then its last word, singular or plural. Ingredients the text doesn't mention stay unlinked.
     */
    private val amountBefore = Regex("""(?<![\w.,/])(\d+(?:[.,/]\d+)?|\d*\s?[½¼¾⅓⅔⅛])\s*([A-Za-z]+\.?)?\s+(?:of\s+)?$""")

    fun linkMentions(text: String, names: List<String>): String {
        var out = text
        for (name in names.distinct().filter { it.none { c -> c in "{}|" } }.sortedByDescending { it.length }) {
            val words = name.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
            // The whole name, then shorter starts of it ("unsalted butter" for "unsalted butter at room
            // temperature"), then its last word ("the thighs" for "Chicken thigh").
            val candidates = (words.size downTo 2).map { words.take(it).joinToString(" ") } +
                listOfNotNull(words.firstOrNull()?.takeIf { words.size == 1 }, words.lastOrNull()?.takeIf { words.size > 1 && it.length >= 3 })
            for (c in candidates) {
                val stem = when {
                    c.endsWith("oes") -> c.removeSuffix("es")
                    c.endsWith("s") && !c.endsWith("ss") && c.length > 3 -> c.removeSuffix("s")
                    else -> c
                }
                val pattern = Regex("(?<![\\w{])" + Regex.escape(stem).replace(" ", "\\E\\s+\\Q") + "(?:e?s)?(?![\\w}])", RegexOption.IGNORE_CASE)
                val linked = Regex("\\{\\{[^{}]*}}").findAll(out).map { it.range }.toList()
                val m = pattern.findAll(out).firstOrNull { hit -> linked.none { hit.range.first in it } } ?: continue
                // "Tip 120g flour": take the step's own amount into the link, so it isn't shown twice.
                // An amount is short, so there's no need to look far back.
                val back = maxOf(0, m.range.first - 40)
                val before = amountBefore.find(out.substring(back, m.range.first))
                val parsed = before?.let { IngredientLineParser.parse("${it.groupValues[1]} ${it.groupValues[2]} x") }
                // A word that isn't a unit ("step 3 add flour") means it isn't the ingredient's amount.
                val part = before?.takeIf { parsed?.amount != null && (it.groupValues[2].isEmpty() || parsed.unit != null) }
                    ?.let { listOfNotNull(it.groupValues[1].trim(), parsed!!.unit).joinToString(" ") }
                val start = if (part != null) back + before.range.first else m.range.first
                out = out.replaceRange(start, m.range.last + 1, if (part != null) "{{$name|$part}}" else "{{$name}}")
                break
            }
        }
        return out
    }
}
