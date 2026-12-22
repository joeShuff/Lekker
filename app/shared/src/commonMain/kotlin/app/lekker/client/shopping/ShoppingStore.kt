package app.lekker.client.shopping

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.Lekker
import app.lekker.client.data.ApiException
import app.lekker.shopping.CheckRequest
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

private const val LIST = "shopping.list"
private const val HINT_SEEN = "shopping.hintSeen"
private const val NO_SHOP = 0L

private fun shopKey(listId: Long) = "shopping.shop.$listId"

/** Turns a list into how it looks after a change. Has to give the same answer when the change is already in there. */
private typealias Edit = (ShoppingListDetail) -> ShoppingListDetail

/**
 * The shopping lists, kept while a household is open so coming back to the page is instant.
 *
 * Every change shows straight away: [detail] is the server's list with the changes still on their way laid on top.
 * They're sent one at a time, in order, and one that fails is simply taken off again.
 */
class ShoppingStore(private val lekker: Lekker) {
    private class Change(val listId: Long, val edit: Edit)

    private val api = lekker.api
    private val preferences = lekker.preferences

    var lists by mutableStateOf<List<ShoppingListSummary>?>(null)
        private set
    var shops by mutableStateOf<List<ShopDto>>(emptyList())
        private set
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set

    /** What went wrong with the last fetch or change. */
    var error by mutableStateOf<String?>(null)
        private set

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

    private var fetched by mutableStateOf<ShoppingListDetail?>(null)
    private var changes by mutableStateOf(emptyList<Change>())

    /** The open list's items as they should look now. Null while it loads. */
    val detail: ShoppingListDetail? by derivedStateOf {
        fetched?.takeIf { it.id == list?.id }?.let { start ->
            changes.filter { it.listId == start.id }.fold(start) { d, change -> change.edit(d) }
        }
    }

    /** Swiped away, but not deleted yet, so it can be undone. */
    var removed by mutableStateOf<List<ShoppingItemDto>>(emptyList())
        private set

    var lingering by mutableStateOf<List<Lingering>>(emptyList())
        private set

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

    private val refreshing = Mutex()

    /** Counts the changes the server has answered, to spot a list fetched before the latest one. */
    private var answered = 0

    /** Fetches everything again. Safe to call at any time. */
    suspend fun refresh() = refreshing.withLock {
        try {
            coroutineScope {
                val newShops = async { api.get<List<ShopDto>>("/api/shops") }
                val newSuggestions = async { api.get<List<Suggestion>>("/api/shopping-suggestions") }
                lists = api.get("/api/shopping-lists")
                shops = newShops.await()
                fetchList()
                suggestions = newSuggestions.await()
            }
            error = null
        } catch (e: ApiException) {
            error = e.message
        }
    }

    private suspend fun fetchList() {
        while (true) {
            val before = answered
            val wanted = list?.id ?: return
            val at = shop?.id
            val fresh = api.get<ShoppingListDetail>("/api/shopping-lists/$wanted" + if (at != null) "?shopId=$at" else "")
            // Otherwise it's out of date already: showing it would undo a change on screen.
            if (before == answered && wanted == list?.id && at == shop?.id) {
                fetched = fresh
                return
            }
        }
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

    private val sending = Mutex()

    /** Shows [edit] now and runs [send], which returns the edit to keep: the same one, or one with the server's version. */
    private fun change(edit: Edit, send: suspend () -> Edit) {
        val change = Change(list?.id ?: return, edit)
        changes = changes + change
        lekker.scope.launch {
            val failure = sending.withLock {
                try {
                    val kept = send()
                    answered++
                    if (fetched?.id == change.listId) fetched = fetched?.let(kept)
                    null
                } catch (e: ApiException) {
                    e.message
                } finally {
                    changes = changes - change
                }
            }
            refresh()
            if (failure != null) error = failure
        }
    }

    fun isTicked(item: ShoppingItemDto) = detail?.items.orEmpty().none { it.id == item.id }

    /** Ticks an item off, or puts it back. It stays in its place until [settle]. */
    fun toggle(item: ShoppingItemDto) {
        if (item.id <= 0) return // Still being added.
        val tick = !isTicked(item)
        if (lingering.none { it.item.id == item.id }) {
            val place = shown.indexOfFirst { it.id == item.id }
            if (place >= 0) lingering = lingering + Lingering(item, shown.take(place).map { it.id })
        }
        val shopId = shop?.id
        val edit: Edit = { d ->
            val items = d.items.filter { it.id != item.id }
            val recent = d.recent.filter { it.id != item.id }
            if (tick) d.copy(items = items, recent = listOf(item) + recent) else d.copy(items = items + item, recent = recent)
        }
        change(edit) {
            if (tick) {
                api.post<ShoppingItemDto, CheckRequest>("/api/shopping-items/${item.id}/check", CheckRequest(shopId))
            } else {
                api.post<ShoppingItemDto, Map<String, String>>("/api/shopping-items/${item.id}/uncheck", emptyMap())
            }
            edit
        }
    }

    /** Lets ticked items leave. Called once nobody has touched the list for a while, so rows never move under a finger. */
    fun settle() {
        lingering = emptyList()
    }

    /** Takes an item off the list without buying it. It can be undone until [deleteRemoved]. */
    fun remove(item: ShoppingItemDto) {
        if (item.id > 0) removed = removed + item
    }

    fun undoRemove() {
        removed = emptyList()
    }

    fun deleteRemoved() {
        val items = removed
        // Lay the deletions on top before showing the rows again, or they'd flash back.
        items.forEach { item -> change(without(item)) { delete(item) } }
        removed = emptyList()
    }

    private fun without(item: ShoppingItemDto): Edit = { d -> d.copy(items = d.items.filter { it.id != item.id }) }

    private suspend fun delete(item: ShoppingItemDto): Edit {
        try {
            api.delete("/api/shopping-items/${item.id}")
        } catch (e: ApiException) {
            // Someone else removed it first, which is just as good.
            if (e.status != HttpStatusCode.NotFound) throw e
        }
        return without(item)
    }

    private var lastTemporaryId = 0L

    /** Adds an item. The server may put it together with one that's already there. */
    fun add(input: ShoppingItemInput) {
        val open = list ?: return
        val typed = input.name?.let { Typed(it.trim(), input.amount, input.unit) } ?: roughParse(input.text.orEmpty())
        val placeholder = ShoppingItemDto(
            id = --lastTemporaryId,
            listId = open.id,
            name = typed.name,
            ingredientId = input.ingredientId,
            amount = typed.amount,
            unit = typed.unit,
            note = input.note,
            priority = input.priority ?: "normal",
            tags = input.tags.orEmpty(),
            categoryId = input.categoryId ?: suggestions.find { sameItemName(typed.name, it.name) }?.categoryId,
            createdAt = Clock.System.now().toString(),
        )
        change({ it.adding(placeholder) }) {
            val item = api.post<ShoppingItemDto, ShoppingItemInput>("/api/shopping-lists/${open.id}/items", input)
            val saved: Edit = { d ->
                d.copy(items = d.items.filter { it.id != item.id } + item, recent = d.recent.filter { it.id != item.id })
            }
            saved
        }
    }

    /** Changes an item's details. Throws when it can't, so the form can stay open and say why. */
    suspend fun save(item: ShoppingItemDto, patch: ShoppingItemPatch) {
        api.patch<ShoppingItemDto, ShoppingItemPatch>("/api/shopping-items/${item.id}", patch)
        answered++
        refresh()
    }

    /** Answers "Check if needed": what's [needed] joins the things to buy, and what's already at home comes off. */
    fun answer(item: ShoppingItemDto, needed: Boolean) =
        if (needed) setCheckIfNeeded(item, false) else change(without(item)) { delete(item) }

    fun undoAnswer(item: ShoppingItemDto, needed: Boolean) {
        if (needed) return setCheckIfNeeded(item, true)
        change({ it.adding(item) }) {
            val again = api.post<ShoppingItemDto, ShoppingItemInput>(
                "/api/shopping-lists/${item.listId}/items",
                ShoppingItemInput(
                    name = item.name,
                    ingredientId = item.ingredientId,
                    amount = item.amount,
                    unit = item.unit,
                    note = item.note,
                    priority = item.priority,
                    tags = item.tags,
                    recipeId = item.recipeId,
                ),
            )
            val saved: Edit = { it.adding(again) }
            saved
        }
    }

    private fun setCheckIfNeeded(item: ShoppingItemDto, check: Boolean) {
        val edit: Edit = { d -> d.copy(items = d.items.map { if (it.id == item.id) it.copy(checkIfNeeded = check) else it }) }
        change(edit) {
            api.patch<ShoppingItemDto, ShoppingItemPatch>("/api/shopping-items/${item.id}", ShoppingItemPatch(checkIfNeeded = check))
            edit
        }
    }

    fun clearRecent() {
        val open = list ?: return
        val edit: Edit = { it.copy(recent = emptyList()) }
        change(edit) {
            api.post<Unit, Map<String, String>>("/api/shopping-lists/${open.id}/clear-checked", emptyMap())
            edit
        }
    }
}

/** With [item] on the list, unless the same thing is there already: the server adds the amounts together. */
private fun ShoppingListDetail.adding(item: ShoppingItemDto): ShoppingListDetail {
    if (items.any { it.id == item.id || it.isSameAs(item) }) return this
    // File it under its aisle straight away if another item already shows that aisle's name.
    val aisle = item.categoryName ?: (items + recent).find { it.categoryId != null && it.categoryId == item.categoryId }?.categoryName
    return copy(items = items + item.copy(categoryName = aisle))
}

private fun ShoppingItemDto.isSameAs(other: ShoppingItemDto) =
    sameItemName(other.name, name) && plainNote() == other.plainNote() && plainTags() == other.plainTags()

/** The note without what the server adds when it puts items together ("+ 2 tins"). */
private fun ShoppingItemDto.plainNote() = note.orEmpty().trim().lowercase().split("; ").filterNot { it.startsWith("+ ") }.joinToString("; ")

private fun ShoppingItemDto.plainTags() = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
