package app.lekker.client.offline

import app.lekker.client.data.lekkerJson
import app.lekker.plan.MealDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.stock.StockItemDto
import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.serializer

/**
 * Something done on this phone that can wait for a connection. It knows what to ask the server for, and what it does to
 * the data on screen, so it can show straight away and be put back on top of fresh data until the server has it.
 *
 * What it does has to come out the same when the server's data already has the change in it.
 *
 * Changes are kept on the phone as JSON, so new fields need defaults and old ones can't be renamed.
 */
@Serializable
sealed class Change {
    /** What it was, for when it can't be saved: "Add milk". */
    abstract val label: String

    internal abstract fun request(): Request

    /** The temporary ids of what it adds. */
    internal open val added: List<Long> get() = emptyList()

    /** The server's ids for what it [added], by temporary id. */
    internal open fun realIds(answer: JsonElement): Map<Long, Long> {
        val id = answer.jsonObject["id"]?.jsonPrimitive?.longOrNull
        return if (id == null) emptyMap() else added.associateWith { id }
    }

    internal open fun onList(list: ShoppingListDetail): ShoppingListDetail = list
    internal open fun onStock(stock: List<StockItemDto>): List<StockItemDto> = stock

    /** [meals] are those planned for the days in [range]. */
    internal open fun onMeals(meals: List<MealDto>, range: ClosedRange<String>): List<MealDto> = meals
}

internal class Request(val method: String, val path: String, val body: JsonElement? = null)

/** Temporary ids are far above any the server gives out, and always 16 digits so they can be found again. */
private const val TEMPORARY = 4_000_000_000_000_000
private var lastTemporary = 0L

internal fun isTemporary(id: Long) = id >= TEMPORARY

/** An id for something the server hasn't heard of yet. */
internal fun temporaryId(): Long {
    // The random part keeps it apart from ones made before the app was last opened, on a clock that has since changed.
    val now = TEMPORARY + Clock.System.now().toEpochMilliseconds() * 1000 + Random.nextInt(1000)
    lastTemporary = maxOf(lastTemporary + 1, now)
    return lastTemporary
}

private val temporaryIds = Regex("""\b\d{16}\b""")

/** The same change with the server's ids in place of temporary ones, wherever they are. */
internal fun Change.withIds(ids: Map<Long, Long>): Change {
    if (ids.isEmpty()) return this
    val json = lekkerJson.encodeToString(Change.serializer(), this)
    return lekkerJson.decodeFromString(Change.serializer(), temporaryIds.replace(json) { (ids[it.value.toLong()] ?: it.value).toString() })
}

/** Whether it's about something [other] adds. */
internal fun Change.needs(other: Change): Boolean {
    if (other.added.isEmpty()) return false
    val json = lekkerJson.encodeToString(Change.serializer(), this)
    return other.added.any { it.toString() in json }
}

internal inline fun <reified T> json(body: T): JsonElement = lekkerJson.encodeToJsonElement(serializer<T>(), body)

internal inline fun <reified T> JsonElement.read(): T = lekkerJson.decodeFromJsonElement(this)

private val listPath = Regex("""/api/shopping-lists/(\d+)""")
private val mealsPath = Regex("""/api/meal-plan\?from=([\d-]+)&to=([\d-]+)""")

/** How changes show in what a GET of [path] answers. Null when they don't. */
@Suppress("UNCHECKED_CAST")
internal fun <T : Any> changesIn(path: String): ((T, Change) -> T)? {
    val list = listPath.matchEntire(path)
    val meals = mealsPath.matchEntire(path)
    return when {
        list != null -> { data, change -> change.onList(data as ShoppingListDetail) as T }
        path == "/api/stock" -> { data, change -> change.onStock(data as List<StockItemDto>) as T }
        meals != null -> {
            val range = meals.groupValues[1]..meals.groupValues[2];
            { data, change -> change.onMeals(data as List<MealDto>, range) as T }
        }
        else -> null
    }
}

/** The server stores a blank note as none. */
internal fun String?.orNoNote() = this?.trim()?.ifEmpty { null }
