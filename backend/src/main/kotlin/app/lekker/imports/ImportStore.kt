package app.lekker.imports

import app.lekker.recipes.RecipeInput
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit

/** A recipe draft as kept on disk, its photo in a file beside it. */
@Serializable
data class StoredRecipe(
    val externalId: String,
    val recipe: RecipeInput,
    val photoFile: String? = null,
    val photoType: String? = null,
    val updateExisting: Boolean = false,
    val ingredientHints: List<IngredientHint> = emptyList(),
    val forMealsOnly: Boolean = false,
)

/** Something a plugin couldn't read. */
@Serializable
data class StoredFailure(val kind: ImportKind, val name: String, val error: String)

/**
 * What a run read from its source, kept on disk so a preview can be applied later without
 * reading the source again. One folder per run under `<data>/imports`, removed after a day.
 */
class ImportStore(val dir: File) {
    private val recipesFile = File(dir, "recipes.jsonl")
    private val mealsFile = File(dir, "meals.jsonl")
    private val itemsFile = File(dir, "items.jsonl")
    private val purchasesFile = File(dir, "purchases.jsonl")
    private val failuresFile = File(dir, "failed.jsonl")
    private val warningsFile = File(dir, "warnings.jsonl")
    private val choicesFile = File(dir, "choices.json")
    val uploads = File(dir, "uploads")
    private var photoCount = 0

    init {
        dir.mkdirs()
    }

    fun exists() = listOf(recipesFile, mealsFile, itemsFile, purchasesFile, failuresFile).any { it.exists() }

    @Synchronized
    fun add(draft: RecipeDraft) {
        val photo = draft.photo?.takeIf { it.bytes.isNotEmpty() }?.let { p ->
            val name = "photo-${photoCount++}"
            File(dir, name).writeBytes(p.bytes)
            name
        }
        append(recipesFile, codec.encodeToString(StoredRecipe.serializer(),
            StoredRecipe(draft.externalId, draft.recipe, photo, draft.photo?.contentType, draft.updateExisting, draft.ingredientHints, draft.forMealsOnly)))
    }

    @Synchronized
    fun add(draft: MealDraft) = append(mealsFile, codec.encodeToString(MealDraft.serializer(), draft))

    @Synchronized
    fun add(draft: ItemDraft) = append(itemsFile, codec.encodeToString(ItemDraft.serializer(), draft))

    @Synchronized
    fun add(draft: PurchaseDraft) = append(purchasesFile, codec.encodeToString(PurchaseDraft.serializer(), draft))

    @Synchronized
    fun fail(f: StoredFailure) = append(failuresFile, codec.encodeToString(StoredFailure.serializer(), f))

    @Synchronized
    fun warn(message: String) = append(warningsFile, codec.encodeToString(kotlinx.serialization.serializer<String>(), message))

    fun recipes(): List<StoredRecipe> = lines(recipesFile).map { codec.decodeFromString(StoredRecipe.serializer(), it) }
    fun meals(): List<MealDraft> = lines(mealsFile).map { codec.decodeFromString(MealDraft.serializer(), it) }
    fun items(): List<ItemDraft> = lines(itemsFile).map { codec.decodeFromString(ItemDraft.serializer(), it) }
    fun purchases(): List<PurchaseDraft> = lines(purchasesFile).map { codec.decodeFromString(PurchaseDraft.serializer(), it) }
    fun failures(): List<StoredFailure> = lines(failuresFile).map { codec.decodeFromString(StoredFailure.serializer(), it) }
    fun warnings(): List<String> = lines(warningsFile).map { codec.decodeFromString(kotlinx.serialization.serializer<String>(), it) }.distinct()
    /** What the user chose on the preview, by source recipe id. */
    fun choices(): Map<String, RecipeChoice> =
        if (choicesFile.exists()) codec.decodeFromString(choicesCodec, choicesFile.readText()) else emptyMap()

    @Synchronized
    fun choose(sourceRecipe: String, choice: RecipeChoice) {
        val all = choices().toMutableMap()
        if (choice.kind == ChoiceKind.AUTO) all.remove(sourceRecipe) else all[sourceRecipe] = choice
        choicesFile.writeText(codec.encodeToString(choicesCodec, all))
    }

    fun photo(r: StoredRecipe): ByteArray? = r.photoFile?.takeIf { photoName.matches(it) }?.let { File(dir, it) }?.takeIf { it.exists() }?.readBytes()

    fun delete() {
        dir.deleteRecursively()
    }

    private fun append(f: File, line: String) = f.appendText(line + "\n")
    private fun lines(f: File) = if (f.exists()) f.readLines().filter { it.isNotBlank() } else emptyList()

    companion object {
        private val photoName = Regex("photo-\\d+")
        private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }
        private val choicesCodec = MapSerializer(String.serializer(), RecipeChoice.serializer())
        /** How long a preview can wait to be applied. */
        val KEEP_FOR_MILLIS: Long = TimeUnit.HOURS.toMillis(24)

        /** Removes run folders older than [KEEP_FOR_MILLIS]. */
        fun sweep(root: File) {
            val cutoff = System.currentTimeMillis() - KEEP_FOR_MILLIS
            root.listFiles()?.filter { it.isDirectory && it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
        }
    }
}
