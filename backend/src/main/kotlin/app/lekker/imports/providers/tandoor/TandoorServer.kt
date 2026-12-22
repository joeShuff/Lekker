package app.lekker.imports.providers.tandoor

import app.lekker.imports.FieldOption
import app.lekker.imports.ImportAction
import app.lekker.imports.ImportField
import app.lekker.imports.ImportInput
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportSink
import app.lekker.imports.IngredientHint
import app.lekker.imports.MealDraft
import app.lekker.imports.RecipeDraft
import app.lekker.imports.ShowWhen
import app.lekker.imports.TextKind
import app.lekker.imports.requiredText
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/**
 * Reads recipes, meal plan history and the cook log straight from a Tandoor server through its
 * API. Tandoor's own export has no meal plans, so this is the only way to bring the history.
 */
object TandoorServer : ImportAction {
    override val id = "server"
    override val name = "From your Tandoor server"
    override val description = "Connect with an API key to bring in recipes and your meal plan history."
    override val connects = true

    private val slots = listOf(
        FieldOption("breakfast", "Breakfast"),
        FieldOption("lunch", "Lunch"),
        FieldOption("dinner", "Dinner"),
        FieldOption("snack", "Snack"),
    )

    override val fields = listOf(
        ImportField.Text("url", "Tandoor URL", required = true, kind = TextKind.URL, placeholder = "http://192.168.1.20:8080",
            help = "The address you open Tandoor at. Lekker calls it from the server it runs on."),
        ImportField.Text("key", "API key", required = true, kind = TextKind.PASSWORD,
            help = "In Tandoor, open Settings, then API, and create a token with read access. It's only used for this import and never saved."),
        ImportField.Checkbox("recipes", "Import recipes", default = true,
            help = "Recipes for imported meals come across with them even when this is off."),
        existingRecipesField.copy(showWhen = ShowWhen("recipes", "true")),
        ImportField.Checkbox("meals", "Import meal plan history", default = true),
        ImportField.Date("from", "Meals from", help = "Leave empty to bring everything.", showWhen = ShowWhen("meals", "true")),
        ImportField.Checkbox("future", "Include future planned meals", default = true, showWhen = ShowWhen("meals", "true")),
        ImportField.Checkbox("cooklog", "Import cook log",
            help = "Tandoor's ratings and comments go on the meal they belong to. Cooks with no planned meal become eaten meals."),
    )

    /** One dropdown per Tandoor meal type, saying which Lekker slot its meals go in. */
    override suspend fun connect(input: ImportInput): List<ImportField> {
        val client = client(input)
        return client.all("api/meal-type/").mapNotNull { t ->
            val id = t["id"].str() ?: return@mapNotNull null
            val name = t["name"].str() ?: return@mapNotNull null
            ImportField.Dropdown(
                id = "slot-$id",
                label = "Tandoor's \u201c$name\u201d meals go in",
                options = slots,
                required = true,
                default = guessSlot(name),
                showWhen = ShowWhen("meals", "true"),
            )
        }
    }

    private fun client(input: ImportInput) =
        TandoorClient(input.requiredText("url", "Tandoor URL"), input.requiredText("key", "API key"))

    fun guessSlot(mealType: String): String {
        val n = mealType.lowercase()
        return when {
            listOf("breakfast", "brunch", "ontbijt", "frühstück").any { it in n } -> "breakfast"
            listOf("lunch", "middag").any { it in n } -> "lunch"
            listOf("snack", "dessert", "pudding", "tussendoor").any { it in n } -> "snack"
            else -> "dinner"
        }
    }

    override suspend fun run(input: ImportInput, out: ImportSink) {
        val client = client(input)
        val update = input.choice("existing") == "update"
        val wantRecipes = input.bool("recipes")
        val wantMeals = input.bool("meals")
        val wantCookLog = input.bool("cooklog")
        val unknownUnits = sortedSetOf<String>(String.CASE_INSENSITIVE_ORDER)
        val sent = mutableMapOf<String, String>() // Tandoor recipe id -> name

        fun sendRecipe(id: String, forMealsOnly: Boolean) {
            if (id in sent) return
            val r = runCatching { client.get("api/recipe/$id/") }.getOrElse {
                out.failed(ImportKind.RECIPES, "Recipe $id", it.message ?: "Couldn't fetch it")
                sent[id] = "Recipe $id"
                return
            }.obj() ?: return
            val hints = mutableListOf<IngredientHint>()
            val recipe = runCatching { TandoorExport.toInput(r.toString(), unknownUnits, hints) }.getOrElse {
                out.failed(ImportKind.RECIPES, r["name"].str() ?: "Recipe $id", it.message ?: "Couldn't read it")
                sent[id] = r["name"].str() ?: "Recipe $id"
                return
            }
            sent[id] = recipe.name
            out.recipe(RecipeDraft(
                externalId = id,
                recipe = recipe,
                photo = r["image"].str()?.let { client.photo(it) },
                updateExisting = update,
                ingredientHints = hints,
                forMealsOnly = forMealsOnly,
            ))
        }

        if (wantRecipes) {
            out.progress("Finding recipes", 0)
            val list = client.all("api/recipe/", mapOf("page_size" to "100")) { done, total -> out.progress("Finding recipes", done, total) }
            list.forEachIndexed { i, r ->
                out.progress("Reading recipes", i, list.size)
                r["id"].str()?.let { sendRecipe(it, forMealsOnly = false) }
            }
        }

        val meals = mutableListOf<MealDraft>()
        val from = input.date("from") ?: LocalDate.of(2000, 1, 1)
        val today = LocalDate.now()
        if (wantMeals) {
            val slotFor = client.all("api/meal-type/").associate { t ->
                val id = t["id"].str().orEmpty()
                id to (input.choice("slot-$id") ?: guessSlot(t["name"].str().orEmpty()))
            }
            out.progress("Reading meal plan", 0)
            // Tandoor only returns the last 90 days unless both dates are given.
            val to = if (input.bool("future")) today.plusYears(5) else today
            val entries = client.all("api/meal-plan/", mapOf("from_date" to from.toString(), "to_date" to to.toString())) { done, total ->
                out.progress("Reading meal plan", done, total)
            }
            for (m in entries) meals += mealDraft(m, slotFor) ?: continue
        }

        if (wantCookLog) {
            out.progress("Reading cook log", 0)
            val cooks = client.all("api/cook-log/") { done, total -> out.progress("Reading cook log", done, total) }
            for (c in cooks) {
                val date = c["created_at"].str()?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
                if (date < from) continue
                val recipeId = c["recipe"].str() ?: c["recipe"].obj()?.get("id").str() ?: continue
                val words = cookComment(c)
                val i = meals.indexOfFirst { it.recipeExternalId == recipeId && it.date == date.toString() }
                if (i >= 0) {
                    if (words != null) meals[i] = meals[i].copy(comment = listOfNotNull(meals[i].comment, words).joinToString("\n"))
                } else {
                    sendRecipe(recipeId, forMealsOnly = !wantRecipes)
                    val name = sent[recipeId] ?: "Recipe $recipeId"
                    meals += MealDraft(
                        externalId = "cook-${c["id"].str()}",
                        date = date.toString(), slot = "dinner", title = name,
                        recipeExternalId = recipeId, recipeName = name,
                        servings = c["servings"].int()?.takeIf { it > 0 }, comment = words, done = true,
                    )
                }
            }
        }

        // Recipes the meals need, so a meal never points at nothing.
        val needed = meals.mapNotNull { it.recipeExternalId }.distinct().filter { it !in sent }
        needed.forEachIndexed { i, id ->
            out.progress("Reading recipes for meals", i, needed.size)
            sendRecipe(id, forMealsOnly = !wantRecipes)
        }
        meals.forEach { out.meal(it) }

        if (unknownUnits.isNotEmpty()) {
            out.warn("These units weren't recognised, so they're kept in the ingredient notes: ${unknownUnits.joinToString(", ")}.")
        }
        if (!wantRecipes && !wantMeals && !wantCookLog) out.warn("Nothing was chosen to import.")
    }

    private fun mealDraft(m: JsonObject, slotFor: Map<String, String>): MealDraft? {
        val id = m["id"].str() ?: return null
        val date = (m["from_date"].str() ?: m["date"].str())?.take(10) ?: return null
        if (runCatching { LocalDate.parse(date) }.isFailure) return null
        val recipe = m["recipe"].obj()
        val recipeName = recipe?.get("name").str() ?: m["recipe_name"].str()
        val title = m["title"].str() ?: recipeName ?: return null
        val type = m["meal_type"].obj()
        val slot = type?.get("id").str()?.let { slotFor[it] } ?: guessSlot(type?.get("name").str() ?: m["meal_type_name"].str().orEmpty())
        return MealDraft(
            externalId = id,
            date = date,
            slot = slot,
            title = title,
            recipeExternalId = recipe?.get("id").str(),
            recipeName = recipeName,
            servings = m["servings"].num()?.let { kotlin.math.ceil(it).toInt() }?.takeIf { it > 0 },
            note = m["note"].str(),
        )
    }

    /** "Rated 4 out of 5. Lovely with rice." */
    private fun cookComment(c: JsonObject): String? {
        val rating = c["rating"].int()?.takeIf { it > 0 }
        val comment = c["comment"].str()
        return listOfNotNull(rating?.let { "Rated $it out of 5." }, comment).joinToString(" ").ifBlank { null }
    }
}
