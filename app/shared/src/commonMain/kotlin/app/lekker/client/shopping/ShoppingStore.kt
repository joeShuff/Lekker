package app.lekker.client.shopping

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.Lekker
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.offline.AddItems
import app.lekker.client.offline.CheckItem
import app.lekker.client.offline.ClearBought
import app.lekker.client.offline.DeleteItem
import app.lekker.client.offline.EditItem
import app.lekker.client.offline.UncheckItem
import app.lekker.client.offline.temporaryId
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import kotlin.time.Clock
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

private const val LIST = "shopping.list"
private const val HINT_SEEN = "shopping.hintSeen"
private const val NO_SHOP = 0L

private fun shopKey(listId: Long) = "shopping.shop.$listId"

/** The shopping lists, and what's happening on the open one. The lists come from [cache], and changes go to the outbox. */
class ShoppingStore(private val lekker: Lekker, private val cache: Cache) {
    private val outbox = lekker.outbox
    private val preferences = lekker.preferences

    private val fetchedLists = cache.of<List<ShoppingListSummary>>("/api/shopping-lists")
    private val fetchedShops = cache.of<List<ShopDto>>("/api/shops")
    private val fetchedSuggestions = cache.of<List<Suggestion>>("/api/shopping-suggestions")

    val lists: List<ShoppingListSummary>? get() = fetchedLists.value
    val shops: List<ShopDto> get() = fetchedShops.value.orEmpty()
    val suggestions: List<Suggestion> get() = fetchedSuggestions.value.orEmpty()

    /** What went wrong with the last fetch. */
    val error: String? get() = fetchedLists.error ?: list?.let { items(it.id).error }

    private var chosenList by mutableStateOf(preferences[LIST])

    /** The open list. */
    val list: ShoppingListSummary? get() = lists?.let { all -> all.find { it.id == chosenList } ?: all.firstOrNull() }

    /** Shops picked on this phone, by list id. Missing means the list's usual shop. */
    private var chosenShops by mutableStateOf(emptyMap<Long, Long>())

    /** The shop we're walking round, or null for none. */
    val shop: ShopDto?
        get() {
            val open = list ?: return null
            val id = chosenShops[open.id] ?: preferences[shopKey(open.id)] ?: open.shopId
            return shops.find { it.id == id }
        }

    /** A list's items, kept once whichever shop they were last sorted for, so changing shop works offline too. */
    private fun items(id: Long): Cached<ShoppingListDetail> {
        val path = "/api/shopping-lists/$id"
        return cache.entry(path, ShoppingListDetail.serializer()) {
            val at = shop?.id
            lekker.api.get(path + if (at != null) "?shopId=$at" else "")
        }
    }

    /** The open list's items as they should look now. Null while it loads. */
    val detail: ShoppingListDetail? get() = list?.let { items(it.id).value }

    /** Swiped away, but not deleted yet, so it can be undone. */
    var removed by mutableStateOf<List<ShoppingItemDto>>(emptyList())
        private set

    private var ticked by mutableStateOf<List<Lingering>>(emptyList())

    /** Just ticked, so still in their places. */
    val lingering: List<Lingering> by derivedStateOf {
        // One that was ticked before the server had heard of it has a new id by now.
        ticked.map { (item, above) -> Lingering(item.copy(id = outbox.realId(item.id)), above.map(outbox::realId)) }
    }

    /** What's left to buy plus what was just ticked, less what was just swiped away. */
    val shown: List<ShoppingItemDto> by derivedStateOf {
        val gone = removed.map { it.id }.toSet()
        detail?.items.orEmpty().withLingering(lingering).filter { it.id !in gone }
    }

    /** What was bought lately, less what's still shown on the list. */
    val recent: List<ShoppingItemDto> by derivedStateOf {
        val stillShown = lingering.map { it.item.id }.toSet()
        detail?.recent.orEmpty().filter { it.id !in stillShown }
    }

    var hintSeen by mutableStateOf(preferences[HINT_SEEN] != null)
        private set

    fun hideHint() {
        hintSeen = true
        preferences[HINT_SEEN] = 1
    }

    // Reading

    /** Fetches everything again. Safe to call at any time. */
    suspend fun refresh() = coroutineScope {
        launch { fetchedSuggestions.refresh() }
        // Which list to fetch, and in what order, depends on these two.
        listOf(launch { fetchedShops.refresh() }, launch { fetchedLists.refresh() }).joinAll()
        list?.let { items(it.id).refresh() }
    }

    fun chooseList(id: Long) {
        settle()
        deleteRemoved()
        chosenList = id
        preferences[LIST] = id
        lekker.scope.launch { refresh() }
    }

    fun chooseShop(id: Long?) {
        val open = list ?: return
        chosenShops = chosenShops + (open.id to (id ?: NO_SHOP))
        preferences[shopKey(open.id)] = id ?: NO_SHOP
        lekker.scope.launch { refresh() }
    }

    // Changing

    fun isTicked(item: ShoppingItemDto) = outbox.realId(item.id).let { id -> detail?.items.orEmpty().none { it.id == id } }

    /** Ticks an item off, or puts it back. It stays in its place until [settle]. */
    fun toggle(item: ShoppingItemDto) {
        val tick = !isTicked(item)
        if (lingering.none { it.item.id == item.id }) {
            val place = shown.indexOfFirst { it.id == item.id }
            if (place >= 0) ticked = ticked + Lingering(item, shown.take(place).map { it.id })
        }
        outbox.send(if (tick) CheckItem(item, shop?.id) else UncheckItem(item))
    }

    /** Lets ticked items leave. Called once nobody has touched the list for a while, so rows never move under a finger. */
    fun settle() {
        ticked = emptyList()
    }

    /** Takes an item off the list without buying it. It can be undone until [deleteRemoved]. */
    fun remove(item: ShoppingItemDto) {
        removed = removed + item
    }

    fun undoRemove() {
        removed = emptyList()
    }

    fun deleteRemoved() {
        // Take them off the list before showing its rows again, or they'd flash back.
        removed.forEach { outbox.send(DeleteItem(it)) }
        removed = emptyList()
    }

    /** Adds an item. The server may put it together with one that's already there. */
    fun add(input: ShoppingItemInput) {
        val open = list ?: return
        val typed = input.name?.let { Typed(it.trim(), input.amount, input.unit) } ?: roughParse(input.text.orEmpty())
        val row = input.toItem(open.id, typed.name).copy(
            amount = typed.amount,
            unit = typed.unit,
            categoryId = input.categoryId ?: suggestions.find { sameItemName(typed.name, it.name) }?.categoryId,
        )
        outbox.send(AddItems(open.id, listOf(input), listOf(row)))
    }

    /** Changes an item's details. Throws when it can't, so the form can stay open and say why. */
    suspend fun save(change: EditItem) {
        if (change.patch != ShoppingItemPatch()) outbox.save(change)
    }

    /** Answers "Check if needed": what's [needed] joins the things to buy, and what's already at home comes off. */
    fun answer(item: ShoppingItemDto, needed: Boolean) =
        outbox.send(if (needed) EditItem(item, ShoppingItemPatch(checkIfNeeded = false)) else DeleteItem(item))

    fun undoAnswer(item: ShoppingItemDto, needed: Boolean) {
        if (needed) return outbox.send(EditItem(item, ShoppingItemPatch(checkIfNeeded = true)))
        val input = ShoppingItemInput(
            name = item.name,
            ingredientId = item.ingredientId,
            amount = item.amount,
            unit = item.unit,
            note = item.note,
            priority = item.priority,
            tags = item.tags,
            recipeId = item.recipeId,
        )
        outbox.send(AddItems(item.listId, listOf(input), listOf(item.copy(id = temporaryId()))))
    }

    fun clearRecent() {
        outbox.send(ClearBought(list?.id ?: return))
    }
}

/** How an item will probably look on the list, until the server says. */
internal fun ShoppingItemInput.toItem(listId: Long, name: String) = ShoppingItemDto(
    id = temporaryId(),
    listId = listId,
    name = name,
    ingredientId = ingredientId,
    amount = amount,
    unit = unit,
    note = note,
    priority = priority ?: "normal",
    tags = tags.orEmpty(),
    categoryId = categoryId,
    recipeId = recipeId,
    createdAt = Clock.System.now().toString(),
)
