package app.lekker.client.shopping.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.domain.AppScope
import app.lekker.client.domain.LekkerException
import app.lekker.client.domain.Preferences
import app.lekker.client.domain.Session
import app.lekker.client.shopping.domain.Lingering
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.shopping.domain.Typed
import app.lekker.client.shopping.domain.roughParse
import app.lekker.client.shopping.domain.sameItemName
import app.lekker.client.shopping.domain.withLingering
import app.lekker.client.ui.action
import app.lekker.ingredients.CategoryDto
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingItemPatch
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val LIST = "shopping.list"
private const val HINT_SEEN = "shopping.hintSeen"
private const val NO_SHOP = 0L

/** How long a removal can be undone. */
private val UNDO_REMOVAL = 6.seconds

/** How long an answer in "Check if needed" can be undone. */
private val UNDO_ANSWER = 8.seconds

/** Ticked items stay where they are until the list has been left alone for this long. */
private val LINGER = 10.seconds

private fun shopKey(listId: Long) = "shopping.shop.$listId"

/** Turns a list into how it looks after a change. Has to give the same answer when the change is already in there. */
private typealias Edit = (ShoppingListDetail) -> ShoppingListDetail

/** An answer in "Check if needed". */
data class Answer(val item: ShoppingItemDto, val needed: Boolean)

/**
 * The shopping lists, and what's happening on the open one.
 *
 * Every change shows straight away: [detail] is the server's list with the changes still on their way laid on top.
 * They're sent one at a time, in order, and one that fails is simply taken off again.
 */
class ShoppingViewModel(
    private val shopping: ShoppingRepository,
    private val preferences: Preferences,
    private val appScope: AppScope,
    session: Session,
    saved: SavedStateHandle,
) : ViewModel() {
    private class Change(val listId: Long, val edit: Edit)

    /** Where the web app manages lists and shops, as that isn't in the app yet. */
    val managePage = session.server.orEmpty() + "/shopping/manage"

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

    val tags: List<String> by derivedStateOf { detail?.items.orEmpty().flatMap { it.tags }.distinct().sorted() }
    val urgentCount: Int by derivedStateOf { detail?.items.orEmpty().count { it.priority == "urgent" } }

    private var chosenTag by saved.saveable { mutableStateOf<String?>(null) }
    private var urgentChosen by saved.saveable { mutableStateOf(false) }

    /** The tag to show only the items of. A filter whose chip has gone would hide everything with no way back. */
    val tag: String? get() = chosenTag?.takeIf { it in tags }
    val onlyUrgent: Boolean get() = urgentChosen && urgentCount > 0

    private val matching: List<ShoppingItemDto> by derivedStateOf {
        shown.filter { (tag == null || tag in it.tags) && (!onlyUrgent || it.priority == "urgent") }
    }

    /** Stored in bulk, so someone should look in the cupboard first. */
    val toCheck: List<ShoppingItemDto> by derivedStateOf { matching.filter { it.checkIfNeeded } }

    /** Everything else, by aisle. It's all under null when it's in the order we walk round the shop. */
    val toBuy: Map<String?, List<ShoppingItemDto>> by derivedStateOf {
        val items = matching.filterNot { it.checkIfNeeded }
        if (detail?.learnedOrder == true && items.isNotEmpty()) mapOf(null to items) else items.groupBy { it.categoryName ?: "Other" }
    }

    fun toggleTag(name: String) {
        chosenTag = name.takeIf { it != tag }
    }

    fun toggleUrgent() {
        urgentChosen = !onlyUrgent
    }

    var showRecent by saved.saveable { mutableStateOf(false) }
        private set

    fun toggleRecent() {
        showRecent = !showRecent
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

    init {
        viewModelScope.launch {
            launch { refresh() }
            shopping.changes.conflate().collect { refresh() }
        }
    }

    /** Fetches everything again. Safe to call at any time. */
    private suspend fun refresh() = refreshing.withLock {
        try {
            coroutineScope {
                val newShops = async { shopping.shops() }
                val newSuggestions = async { shopping.suggestions() }
                lists = shopping.lists()
                shops = newShops.await()
                fetchList()
                suggestions = newSuggestions.await()
            }
            error = null
        } catch (e: LekkerException) {
            error = e.message
        }
    }

    private suspend fun fetchList() {
        while (true) {
            val before = answered
            val wanted = list?.id ?: return
            val at = shop?.id
            val fresh = shopping.list(wanted, at)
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
        chosenTag = null
        urgentChosen = false
        lastAnswer = null
        viewModelScope.launch { refresh() }
    }

    fun chooseShop(id: Long?) {
        val open = list ?: return
        chosenShops = chosenShops + (open.id to (id ?: NO_SHOP))
        preferences[shopKey(open.id)] = id ?: NO_SHOP
        viewModelScope.launch { refresh() }
    }

    // Changing

    private val sending = Mutex()

    /** Shows [edit] now and runs [send], which returns the edit to keep: the same one, or one with the server's version. */
    private fun change(edit: Edit, send: suspend () -> Edit) {
        val change = Change(list?.id ?: return, edit)
        changes = changes + change
        appScope.launch {
            val failure = sending.withLock {
                try {
                    val kept = send()
                    answered++
                    if (fetched?.id == change.listId) fetched = fetched?.let(kept)
                    null
                } catch (e: LekkerException) {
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
            if (tick) shopping.check(item.id, shopId) else shopping.uncheck(item.id)
            edit
        }
        touched()
    }

    private var settling: Job? = null

    /** Someone has just touched the list. Ticked items only leave once nobody has for a while, so rows never move under a finger. */
    fun touched() {
        settling?.cancel()
        if (lingering.isEmpty()) return
        settling = viewModelScope.launch {
            delay(LINGER)
            settle()
        }
    }

    private fun settle() {
        lingering = emptyList()
    }

    private var deleting: Job? = null

    /** Takes an item off the list without buying it. It can be undone until [deleteRemoved]. */
    fun remove(item: ShoppingItemDto) {
        if (item.id <= 0) return
        removed = removed + item
        deleting?.cancel()
        deleting = viewModelScope.launch {
            delay(UNDO_REMOVAL)
            deleteRemoved()
        }
    }

    fun undoRemove() {
        removed = emptyList()
    }

    /** Also for leaving the page or the app, so a removal is never forgotten. */
    fun deleteRemoved() {
        val items = removed
        // Lay the deletions on top before showing the rows again, or they'd flash back.
        items.forEach { item -> change(without(item)) { delete(item) } }
        removed = emptyList()
    }

    private fun without(item: ShoppingItemDto): Edit = { d -> d.copy(items = d.items.filter { it.id != item.id }) }

    private suspend fun delete(item: ShoppingItemDto): Edit {
        shopping.delete(item.id)
        return without(item)
    }

    private var lastTemporaryId = 0L

    val newItem = NewItem(saved, { suggestions }, ::add)

    private fun add(input: ShoppingItemInput) {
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
            val item = shopping.add(open.id, input)
            val saved: Edit = { d ->
                d.copy(items = d.items.filter { it.id != item.id } + item, recent = d.recent.filter { it.id != item.id })
            }
            saved
        }
    }

    /** The item whose details are open. */
    var editing by mutableStateOf<ItemForm?>(null)
        private set
    val saving = action()

    /** Null until they've loaded. Without them the aisle can't be changed, but everything else can. */
    var aisles by mutableStateOf<List<CategoryDto>?>(null)
        private set

    fun edit(item: ShoppingItemDto) {
        saving.clearError()
        editing = ItemForm(item)
        viewModelScope.launch {
            try {
                aisles = shopping.aisles()
            } catch (_: LekkerException) {
            }
        }
    }

    fun stopEditing() {
        editing = null
    }

    fun save(form: ItemForm) = saving.run {
        shopping.edit(form.item.id, form.patch())
        answered++
        refresh()
        if (editing == form) stopEditing()
    }

    /** The last answer in "Check if needed", while it can be undone. */
    var lastAnswer by mutableStateOf<Answer?>(null)
        private set

    /** Answers "Check if needed": what's [needed] joins the things to buy, and what's already at home comes off. */
    fun answer(item: ShoppingItemDto, needed: Boolean) {
        if (needed) setCheckIfNeeded(item, false) else change(without(item)) { delete(item) }
        val answer = Answer(item, needed)
        lastAnswer = answer
        viewModelScope.launch {
            delay(UNDO_ANSWER)
            if (lastAnswer === answer) lastAnswer = null
        }
    }

    fun undoAnswer() {
        val (item, needed) = lastAnswer ?: return
        lastAnswer = null
        if (needed) return setCheckIfNeeded(item, true)
        change({ it.adding(item) }) {
            val again = shopping.add(
                item.listId,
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
            shopping.edit(item.id, ShoppingItemPatch(checkIfNeeded = check))
            edit
        }
    }

    fun clearRecent() {
        val open = list ?: return
        val edit: Edit = { it.copy(recent = emptyList()) }
        change(edit) {
            shopping.clearBought(open.id)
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
