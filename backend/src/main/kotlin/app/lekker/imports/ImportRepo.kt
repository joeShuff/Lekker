package app.lekker.imports

import app.lekker.core.MAX_NAME
import app.lekker.core.now
import app.lekker.household.HouseholdMembers
import app.lekker.household.Users
import app.lekker.ingredients.Categories
import app.lekker.ingredients.Ingredients
import app.lekker.ingredients.findIngredientByName
import app.lekker.ingredients.nameForms
import app.lekker.plan.MealInput
import app.lekker.plan.MealPatch
import app.lekker.plan.MealPlan
import app.lekker.plan.addMeal
import app.lekker.plan.parseDate
import app.lekker.plan.updateMeal
import app.lekker.recipes.RecipePhotos
import app.lekker.recipes.Recipes
import app.lekker.recipes.getRecipe
import app.lekker.recipes.keepingLinks
import app.lekker.recipes.saveRecipe
import app.lekker.shopping.itemToBuy
import app.lekker.shopping.listPurchases
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

private val codec = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

// ---- Runs ----

fun JdbcTransaction.createRun(householdId: Long, userId: Long?, provider: String, action: String, preview: Boolean, settings: Map<String, String>): Long =
    ImportRuns.insertAndGetId {
        it[ImportRuns.householdId] = householdId
        it[ImportRuns.provider] = provider
        it[ImportRuns.action] = action
        it[status] = RunStatus.RUNNING.wire()
        it[ImportRuns.preview] = preview
        it[ImportRuns.settings] = codec.encodeToString(MapSerializer(String.serializer(), String.serializer()), settings)
        it[startedBy] = userId
        it[startedAt] = now()
    }.value

fun JdbcTransaction.setRunProgress(id: Long, progress: RunProgress) {
    ImportRuns.update({ ImportRuns.id eq id }) { it[ImportRuns.progress] = codec.encodeToString(RunProgress.serializer(), progress) }
}

fun JdbcTransaction.setRunStatus(id: Long, status: RunStatus, report: ImportReport? = null, error: String? = null) {
    ImportRuns.update({ ImportRuns.id eq id }) {
        it[ImportRuns.status] = status.wire()
        if (report != null) it[ImportRuns.report] = codec.encodeToString(ImportReport.serializer(), report)
        it[ImportRuns.error] = error
        if (status != RunStatus.RUNNING) {
            it[finishedAt] = now()
            it[progress] = null
        }
    }
}

/** A run's raw row fields the service needs, or null when it isn't this household's. */
data class RunRow(val id: Long, val provider: String, val action: String, val status: RunStatus, val preview: Boolean, val report: ImportReport?)

fun JdbcTransaction.runRow(householdId: Long, id: Long): RunRow? =
    ImportRuns.selectAll().where { (ImportRuns.id eq id) and (ImportRuns.householdId eq householdId) }.singleOrNull()?.let {
        RunRow(it[ImportRuns.id].value, it[ImportRuns.provider], it[ImportRuns.action], status(it), it[ImportRuns.preview], report(it))
    }

/** A run as stored. */
data class RunRecord(
    val id: Long, val provider: String, val action: String, val status: RunStatus, val preview: Boolean,
    val startedAt: String, val finishedAt: String?, val progress: RunProgress?, val report: ImportReport?, val error: String?,
)

fun JdbcTransaction.runs(householdId: Long, limit: Int, id: Long? = null): List<RunRecord> =
    ImportRuns.selectAll()
        .where { (ImportRuns.householdId eq householdId).let { w -> if (id != null) w and (ImportRuns.id eq id) else w } }
        .orderBy(ImportRuns.startedAt to SortOrder.DESC, ImportRuns.id to SortOrder.DESC)
        .limit(limit)
        .map {
            RunRecord(
                it[ImportRuns.id].value, it[ImportRuns.provider], it[ImportRuns.action], status(it), it[ImportRuns.preview],
                it[ImportRuns.startedAt].toString(), it[ImportRuns.finishedAt]?.toString(), progress(it), report(it), it[ImportRuns.error],
            )
        }

/** Runs left "running" by a restart can never finish. */
fun JdbcTransaction.failAbandonedRuns(active: Set<Long>) {
    ImportRuns.selectAll().where { ImportRuns.status eq RunStatus.RUNNING.wire() }
        .map { it[ImportRuns.id].value }
        .filter { it !in active }
        .forEach { setRunStatus(it, RunStatus.FAILED, error = "Lekker restarted during this import. Run it again: anything already imported is skipped.") }
}

private fun status(row: ResultRow) = RunStatus.entries.first { it.wire() == row[ImportRuns.status] }
private fun report(row: ResultRow) = row[ImportRuns.report]?.let { codec.decodeFromString(ImportReport.serializer(), it) }
private fun progress(row: ResultRow) = row[ImportRuns.progress]?.let { codec.decodeFromString(RunProgress.serializer(), it) }

private fun RunStatus.wire() = name.lowercase()
private fun ImportKind.wire() = name.lowercase()

// ---- Links ----

private fun JdbcTransaction.linked(householdId: Long, provider: String, kind: ImportKind, externalId: String): Long? =
    ImportLinks.select(ImportLinks.lekkerId).where {
        (ImportLinks.householdId eq householdId) and (ImportLinks.provider eq provider) and
            (ImportLinks.kind eq kind.wire()) and (ImportLinks.externalId eq externalId)
    }.singleOrNull()?.get(ImportLinks.lekkerId)

private fun JdbcTransaction.link(householdId: Long, provider: String, kind: ImportKind, externalId: String, lekkerId: Long) {
    ImportLinks.upsert {
        it[ImportLinks.householdId] = householdId
        it[ImportLinks.provider] = provider
        it[ImportLinks.kind] = kind.wire()
        it[ImportLinks.externalId] = externalId
        it[ImportLinks.lekkerId] = lekkerId
    }
}

private fun JdbcTransaction.recipeExists(householdId: Long, id: Long) =
    Recipes.select(Recipes.id).where { (Recipes.id eq id) and (Recipes.householdId eq householdId) }.any()

private fun JdbcTransaction.mealExists(householdId: Long, id: Long) =
    MealPlan.select(MealPlan.id).where { (MealPlan.id eq id) and (MealPlan.householdId eq householdId) }.any()

/** The Lekker recipe a source recipe was imported as, if it's still there. */
fun JdbcTransaction.linkedRecipe(householdId: Long, provider: String, externalId: String): Long? =
    linked(householdId, provider, ImportKind.RECIPES, externalId)?.takeIf { recipeExists(householdId, it) }

private fun JdbcTransaction.recipeByName(householdId: Long, name: String): Long? =
    Recipes.select(Recipes.id).where { (Recipes.householdId eq householdId) and (Recipes.name.lowerCase() eq name.trim().lowercase()) }
        .orderBy(Recipes.id).firstOrNull()?.get(Recipes.id)?.value

// ---- Recipes ----

/** What importing a recipe does: [outcome], to the recipe [lekkerId] when Lekker already has it. */
data class RecipeMatch(val outcome: Outcome, val lekkerId: Long?, val reason: String?)

/** Every recipe in the household, for choosing between them. */
fun JdbcTransaction.recipeRefs(householdId: Long): List<RecipeRef> =
    Recipes.select(Recipes.id, Recipes.name).where { Recipes.householdId eq householdId }
        .orderBy(Recipes.id).map { RecipeRef(it[Recipes.id].value, it[Recipes.name]) }

fun JdbcTransaction.recipeRef(householdId: Long, id: Long): RecipeRef? =
    Recipes.select(Recipes.id, Recipes.name).where { (Recipes.id eq id) and (Recipes.householdId eq householdId) }
        .singleOrNull()?.let { RecipeRef(it[Recipes.id].value, it[Recipes.name]) }

/**
 * Decides what importing [r] would do, without changing anything. The user's [choice] on the
 * preview comes first.
 */
fun JdbcTransaction.matchRecipe(householdId: Long, provider: String, r: StoredRecipe, choice: RecipeChoice? = null): RecipeMatch {
    when (choice?.kind) {
        ChoiceKind.OMIT -> return RecipeMatch(Outcome.OMIT, null, "Left out")
        ChoiceKind.LINK -> recipeRef(householdId, choice.recipeId!!)?.let {
            return RecipeMatch(Outcome.LINK, it.id, "Linked to \"${it.name}\" in Lekker")
        }
        else -> {}
    }
    linkedRecipe(householdId, provider, r.externalId)?.let { id ->
        // Ids are only unique within one source, so say which recipe it is when that isn't clear from the name.
        val other = recipeRef(householdId, id)?.name?.takeIf { !it.equals(r.recipe.name, ignoreCase = true) }
        val before = if (other == null) "Imported before" else "Imported before as \"$other\""
        return if (r.updateExisting) RecipeMatch(Outcome.UPDATE, id, "$before; updated from the source")
        else RecipeMatch(Outcome.SKIP, id, before)
    }
    // By name, not source link: Tandoor often has several versions of one web page's recipe.
    recipeByName(householdId, r.recipe.name)?.let { id ->
        return if (r.updateExisting) RecipeMatch(Outcome.UPDATE, id, "Lekker already has a recipe with this name; updated from the source")
        else RecipeMatch(Outcome.LINK, id, "Lekker already has a recipe with this name")
    }
    return RecipeMatch(Outcome.CREATE, null, null)
}

/**
 * Saves [r] as [match] decided and links it to its source id. A recipe that's updated keeps its
 * photos and its links to other recipes; the source's photo is only added when it had none. Returns the recipe id.
 */
fun JdbcTransaction.saveImportedRecipe(householdId: Long, userId: Long?, provider: String, r: StoredRecipe, match: RecipeMatch, photoId: Long?): Long {
    val id = when (match.outcome) {
        Outcome.CREATE -> saveRecipe(householdId, userId, r.recipe.copy(photoIds = listOfNotNull(photoId)))
        Outcome.UPDATE -> {
            val kept = RecipePhotos.select(RecipePhotos.photoId).where { RecipePhotos.recipeId eq match.lekkerId!! }
                .orderBy(RecipePhotos.position).map { it[RecipePhotos.photoId] }
            val recipe = r.recipe.copy(photoIds = kept.ifEmpty { listOfNotNull(photoId) }).keepingLinks(getRecipe(householdId, match.lekkerId!!))
            saveRecipe(householdId, userId, recipe, match.lekkerId)
        }
        else -> match.lekkerId!!
    }
    if (match.outcome == Outcome.CREATE || match.outcome == Outcome.UPDATE) applyIngredientHints(householdId, r.ingredientHints)
    link(householdId, provider, ImportKind.RECIPES, r.externalId, id)
    return id
}

// ---- Meals ----

/**
 * The recipe a meal is for: the one the user chose on the preview, else the one imported from the
 * same source, else one with its name. None when the user left its recipe out.
 */
fun JdbcTransaction.mealRecipe(householdId: Long, provider: String, m: MealDraft, choice: RecipeChoice? = null): Long? {
    when (choice?.kind) {
        ChoiceKind.OMIT -> return null
        ChoiceKind.LINK -> choice.recipeId?.takeIf { recipeExists(householdId, it) }?.let { return it }
        else -> {}
    }
    return m.recipeExternalId?.let { linkedRecipe(householdId, provider, it) }
        ?: m.recipeName?.let { recipeByName(householdId, it) }
}

data class MealMatch(val outcome: Outcome, val lekkerId: Long?, val reason: String?)

/** Decides what importing [m] for [recipeId] would do, without changing anything. */
fun JdbcTransaction.matchMeal(householdId: Long, provider: String, m: MealDraft, recipeId: Long?): MealMatch {
    linked(householdId, provider, ImportKind.MEALS, m.externalId)?.takeIf { mealExists(householdId, it) }
        ?.let { return MealMatch(Outcome.SKIP, it, "Imported before") }
    val date = parseDate(m.date)
    val sameDay = MealPlan.select(MealPlan.id, MealPlan.recipeId, MealPlan.title)
        .where { (MealPlan.householdId eq householdId) and (MealPlan.date eq date) and (MealPlan.slot eq m.slot) }
        .firstOrNull { row ->
            if (recipeId != null) row[MealPlan.recipeId] == recipeId
            else row[MealPlan.title].equals(m.title.trim(), ignoreCase = true)
        }
    if (sameDay != null) return MealMatch(Outcome.LINK, sameDay[MealPlan.id].value, "Already planned that day")
    return MealMatch(Outcome.CREATE, null, null)
}

/** Saves [m] as [match] decided and links it. Returns the meal id. */
fun JdbcTransaction.saveImportedMeal(householdId: Long, userId: Long?, provider: String, m: MealDraft, match: MealMatch, recipeId: Long?): Long {
    val id = if (match.outcome == Outcome.CREATE) {
        val mealId = addMeal(householdId, userId, MealInput(
            date = m.date, slot = m.slot, title = m.title, recipeId = recipeId,
            servings = m.servings?.coerceIn(1, 100), note = m.note, done = m.done,
        ))
        if (m.comment != null) updateMeal(householdId, mealId, MealPatch(comment = m.comment))
        mealId
    } else match.lekkerId!!
    link(householdId, provider, ImportKind.MEALS, m.externalId, id)
    return id
}

// ---- Shopping ----

data class ItemMatch(val outcome: Outcome, val lekkerId: Long?, val reason: String?)

/** Decides what importing [item] would do, without changing anything. [lists] are the household's, by id. */
fun JdbcTransaction.matchItem(householdId: Long, item: ItemDraft, lists: Map<Long, String>): ItemMatch {
    val list = lists[item.listId] ?: throw ImportProblem("The list it was going on has been deleted")
    return itemToBuy(householdId, item.listId, item.name)?.let { ItemMatch(Outcome.LINK, it, "Already on $list") }
        ?: ItemMatch(Outcome.CREATE, null, "Goes on $list")
}

data class MemberRef(val id: Long, val name: String, val email: String)

/** Who's in the household, to match the people in a source to. */
fun JdbcTransaction.memberRefs(householdId: Long): List<MemberRef> =
    HouseholdMembers.join(Users, JoinType.INNER, HouseholdMembers.userId, Users.id)
        .select(Users.id, Users.displayName, Users.email).where { HouseholdMembers.householdId eq householdId }
        .map { MemberRef(it[Users.id].value, it[Users.displayName], it[Users.email]) }

/** What the household has bought on each day, to leave out what Lekker already knows about. */
class BoughtDays(private val ingredientOf: (String) -> Long?) {
    private val seen = mutableSetOf<Pair<LocalDate, String>>()
    private val keys = mutableMapOf<String, List<String>>()

    private fun keysOf(name: String, ingredientId: Long?) = listOfNotNull(ingredientId?.let { "i:$it" }) + nameForms(name).map { "n:$it" }

    /** Notes that this was bought at [at]. False when it was already bought that day. */
    fun add(name: String, at: OffsetDateTime, ingredientId: Long? = null): Boolean {
        val day = at.atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
        val mine = keys.getOrPut("$ingredientId $name") { keysOf(name, ingredientId ?: ingredientOf(name)) }.map { day to it }
        return mine.none { it in seen }.also { seen += mine }
    }
}

/** The days things were bought, from the earliest of [drafts] on. */
fun JdbcTransaction.boughtDays(householdId: Long, drafts: List<PurchaseDraft>): BoughtDays {
    val days = BoughtDays { findIngredientByName(householdId, it) }
    val first = drafts.minOfOrNull { OffsetDateTime.parse(it.at) } ?: return days
    // A day earlier, for things bought before it on the same day.
    listPurchases(householdId, first.minusDays(1), null).forEach { days.add(it.name, OffsetDateTime.parse(it.boughtAt), it.ingredientId) }
    return days
}

// ---- Ingredient details ----

/** Gives new ingredients the plural and aisle the source had for them, without changing ones already set. */
fun JdbcTransaction.applyIngredientHints(householdId: Long, hints: List<IngredientHint>) {
    if (hints.isEmpty()) return
    val cats = Categories.selectAll().where { Categories.householdId eq householdId }
        .associate { it[Categories.name].lowercase() to it[Categories.id].value }.toMutableMap()
    for (hint in hints) {
        val id = findIngredientByName(householdId, hint.name) ?: continue
        val row = Ingredients.selectAll().where { Ingredients.id eq id }.single()
        if (hint.pluralName != null && hint.pluralName.length <= MAX_NAME && row[Ingredients.pluralName] == null) {
            Ingredients.update({ Ingredients.id eq id }) { it[pluralName] = hint.pluralName }
        }
        if (hint.aisle != null && hint.aisle.length <= MAX_NAME && row[Ingredients.categoryId] == null) {
            val aisle = hint.aisle
            val catId = cats[aisle.lowercase()] ?: matchAisle(aisle, cats) ?: cats.getOrPut(aisle.lowercase()) {
                val next = Categories.select(Categories.position.max()).where { Categories.householdId eq householdId }
                    .single()[Categories.position.max()]?.plus(1) ?: 0
                Categories.insertAndGetId {
                    it[Categories.householdId] = householdId
                    it[name] = aisle
                    it[position] = next
                }.value
            }
            Ingredients.update({ Ingredients.id eq id }) { it[categoryId] = catId }
        }
    }
}

/** Common supermarket aisle names, matched to Lekker's default aisles so imports don't add near-duplicates. */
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

fun matchAisle(name: String, aisles: Map<String, Long>): Long? {
    val key = name.trim().lowercase()
    val normalised = key.replace(" and ", " & ")
    return aisles[normalised] ?: aisleAliases[key]?.let { aisles[it.lowercase()] }
}

fun JdbcTransaction.recipeHasPhotos(recipeId: Long) =
    RecipePhotos.select(RecipePhotos.photoId).where { RecipePhotos.recipeId eq recipeId }.any()
