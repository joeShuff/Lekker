package app.lekker.imports

import app.lekker.recipes.RecipeInput
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/*
 * The API an import plugin is written against. A plugin is a class in
 * app.lekker.imports.providers that implements [ImportProvider]; the registry finds it at
 * startup. Plugins describe their settings as [ImportField]s, which the Import page turns into
 * a form, and hand what they read to an [ImportSink]. They never touch the database: the
 * engine matches, links and saves what they send.
 */

/** A place recipes, meals or shopping can come from, such as Tandoor or a recipe website. */
interface ImportProvider {
    /** Stable, lower-case id used in URLs and import links, e.g. "tandoor". Never change it once used. */
    val id: String
    val name: String
    val description: String
    /** A lucide icon name for the provider's card, e.g. "chef-hat". */
    val icon: String
    /** True when it only brings in shopping, so it's hidden from households with shopping turned off. */
    val shoppingOnly: Boolean get() = false
    val actions: List<ImportAction>
}

/** One way of importing from a provider, such as "From an export zip". */
interface ImportAction {
    /** Unique within its provider. */
    val id: String
    val name: String
    val description: String
    val fields: List<ImportField>
    /** Whether the form offers "Preview before importing". Off for actions that bring in a single recipe. */
    val previewable: Boolean get() = true

    /**
     * True when the action needs to reach its source before it can show all its fields, such as
     * Tandoor's meal types. The form then has a Connect step that calls [connect].
     */
    val connects: Boolean get() = false

    /**
     * Checks the source can be reached with what's in [fields] so far and returns the fields
     * that depend on it. Called again when the import starts, to check those fields' values.
     */
    suspend fun connect(input: ImportInput): List<ImportField> = emptyList()

    /**
     * Reads the source and sends everything it finds to [out]. Throw [ImportProblem] for a
     * problem the user can fix ("That API key was refused"); its message is shown as it is.
     */
    suspend fun run(input: ImportInput, out: ImportSink)
}

/** A problem with what the user gave an import, shown to them word for word. */
open class ImportProblem(message: String) : RuntimeException(message)

/** An option of a dropdown or radio field. */
@Serializable
data class FieldOption(val value: String, val label: String)

/** Shows a field only while another field has a given value, e.g. a checkbox is "true". */
@Serializable
data class ShowWhen(val field: String, val equals: String)

@Serializable
enum class TextKind {
    @SerialName("plain") PLAIN,
    @SerialName("url") URL,
    /** Hidden while typed, and never stored, logged or put in a report. */
    @SerialName("password") PASSWORD,
}

/** A setting an action asks for. The Import page draws one control per field type. */
@Serializable
sealed class ImportField {
    abstract val id: String
    abstract val label: String
    abstract val help: String?
    abstract val required: Boolean
    abstract val showWhen: ShowWhen?

    @Serializable @SerialName("text")
    data class Text(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val kind: TextKind = TextKind.PLAIN,
        val placeholder: String? = null,
    ) : ImportField()

    @Serializable @SerialName("checkbox")
    data class Checkbox(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val showWhen: ShowWhen? = null,
        val default: Boolean = false,
    ) : ImportField() {
        override val required: Boolean get() = false
    }

    @Serializable @SerialName("dropdown")
    data class Dropdown(
        override val id: String,
        override val label: String,
        val options: List<FieldOption>,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val default: String? = null,
    ) : ImportField()

    @Serializable @SerialName("radio")
    data class Radio(
        override val id: String,
        override val label: String,
        val options: List<FieldOption>,
        override val help: String? = null,
        override val showWhen: ShowWhen? = null,
        val default: String = options.first().value,
    ) : ImportField() {
        override val required: Boolean get() = true
    }

    @Serializable @SerialName("file")
    data class FileUpload(
        override val id: String,
        override val label: String,
        /** File types the picker offers, e.g. ".zip" or "application/json". */
        val accept: List<String> = emptyList(),
        override val help: String? = null,
        override val required: Boolean = true,
        override val showWhen: ShowWhen? = null,
    ) : ImportField()

    @Serializable @SerialName("date")
    data class Date(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val default: String? = null,
    ) : ImportField()

    @Serializable @SerialName("number")
    data class Number(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val default: Int? = null,
        val min: Int? = null,
        val max: Int? = null,
    ) : ImportField()
}

/** What the user filled in, already checked against the action's fields. */
interface ImportInput {
    /** A text field's value, or null when it was left empty. */
    fun text(id: String): String?
    fun bool(id: String): Boolean
    /** A dropdown or radio field's chosen value. */
    fun choice(id: String): String?
    fun date(id: String): java.time.LocalDate?
    fun number(id: String): Int?
    /** An uploaded file, removed when the import finishes. */
    fun file(id: String): File?
    /** The household's shopping lists by id, for choosing where items go. */
    val shoppingLists: List<FieldOption>
}

/**
 * A text field's value, or an [ImportProblem] naming [label] when it's empty. The engine checks
 * required fields before an action runs, so this only fails if an action is called some other way.
 */
fun ImportInput.requiredText(id: String, label: String): String =
    text(id)?.trim()?.ifEmpty { null } ?: throw ImportProblem("$label is needed")

/** Where a plugin sends what it reads. */
interface ImportSink {
    fun recipe(draft: RecipeDraft)
    fun meal(draft: MealDraft)
    fun item(draft: ItemDraft)
    fun purchase(draft: PurchaseDraft)
    /** Shown on the progress bar: "Reading recipes", 12 of 127. [total] may be unknown. */
    fun progress(label: String, done: Int, total: Int? = null)
    /** Something the user should know about, shown in the report. */
    fun warn(message: String)
    /** Something that couldn't be read at all, such as a broken file in an export. */
    fun failed(kind: ImportKind, name: String, error: String)
}

@Serializable
enum class ImportKind {
    @SerialName("recipes") RECIPES,
    @SerialName("meals") MEALS,
    /** What's still to buy. */
    @SerialName("items") ITEMS,
    /** What was bought before. */
    @SerialName("purchases") PURCHASES,
}

/** A photo a plugin has already fetched or unpacked. */
class PhotoData(val bytes: ByteArray, val contentType: String?)

/** What a source knows about an ingredient beyond its name: its plural and supermarket aisle. */
@Serializable
data class IngredientHint(val name: String, val pluralName: String? = null, val aisle: String? = null)

/** A recipe from any source, in Lekker's own shape. */
class RecipeDraft(
    /** The recipe's id in the source, so running the import again finds it. */
    val externalId: String,
    val recipe: RecipeInput,
    val photo: PhotoData? = null,
    /** Overwrite a recipe Lekker already has with this one, rather than skip it. */
    val updateExisting: Boolean = false,
    val ingredientHints: List<IngredientHint> = emptyList(),
    /**
     * Only sent so meals can bring their recipe with them: imported when a meal needs it and
     * Lekker doesn't have it, never on its own. For when the user chose not to import recipes.
     */
    val forMealsOnly: Boolean = false,
)

/** A meal that was planned or eaten, from any source. */
@Serializable
data class MealDraft(
    val externalId: String,
    val date: String,
    /** breakfast, lunch, dinner or snack. */
    val slot: String,
    val title: String,
    /** The source id of its recipe, matched against recipes imported from the same provider. */
    val recipeExternalId: String? = null,
    /** Used to find the recipe by name when it wasn't imported from this provider. */
    val recipeName: String? = null,
    val servings: Int? = null,
    val note: String? = null,
    val comment: String? = null,
    val done: Boolean = false,
)

/** Something still to buy, going on the Lekker list [listId]: one of [ImportInput.shoppingLists]. */
@Serializable
data class ItemDraft(
    val listId: Long,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val urgent: Boolean = false,
)

/** Something that was bought. Bought twice in a day counts once, so there's no need for a source id. */
@Serializable
data class PurchaseDraft(
    /** When, as an ISO date and time with an offset. */
    val at: String,
    val name: String,
    val amount: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    /** Who bought it, matched to a member of the household by email or else name. */
    val byName: String? = null,
    val byEmail: String? = null,
)
