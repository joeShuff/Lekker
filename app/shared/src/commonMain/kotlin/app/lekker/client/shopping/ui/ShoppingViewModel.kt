package app.lekker.client.shopping.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.domain.Preferences
import app.lekker.client.domain.temporaryId
import app.lekker.client.ingredients.domain.AisleRepository
import app.lekker.client.shopping.domain.Lingering
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.shopping.domain.Typed
import app.lekker.client.shopping.domain.roughParse
import app.lekker.client.shopping.domain.sameItemName
import app.lekker.client.shopping.domain.toItem
import app.lekker.client.shopping.domain.withLingering
import app.lekker.client.ui.action
import app.lekker.client.ui.watch
import app.lekker.ingredients.CategoryDto
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.shopping.Suggestion
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

private const val LIST = "shopping.list"
private const val HINT_SEEN = "shopping.hintSeen"

/** How long a removal can be undone. */
private val UNDO_REMOVAL = 6.seconds

/** How long an answer in "Check if needed" can be undone. */
private val UNDO_ANSWER = 8.seconds

/** Ticked items stay where they are until the list has been left alone for this long. */
private val LINGER = 10.seconds

/** An answer in "Check if needed". */
data class Answer(val item: ShoppingItemDto, val needed: Boolean)

/** The shopping lists, and what's happening on the open one. Every change shows straight away, and is sent when it can be. */
class ShoppingViewModel(
    private val shopping: ShoppingRepository,
    aisleRepository: AisleRepository,
    private val preferences: Preferences,
    saved: SavedStateHandle,
) : ViewModel() {
    private val fetchedLists = shopping.allLists()
    private val fetchedShops = shopping.allShops()
    private val fetchedSuggestions = shopping.suggestions()

    val lists: List<ShoppingListSummary>? get() = fetchedLists.value
    val shops: List<ShopDto> get() = fetchedShops.value.orEmpty()
    private val suggestions: List<Suggestion> get() = fetchedSuggestions.value.orEmpty()

    /** What went wrong with the last fetch. */
    val error: String? get() = fetchedLists.error ?: list?.let { shopping.list(it.id).error }

    private var chosenList by mutableStateOf(preferences[LIST])

    /** The open list. */
    val list: ShoppingListSummary? get() = lists?.let { all -> all.find { it.id == chosenList } ?: all.firstOrNull() }

    /** The shop we're walking round, or null for none. */
    val shop: ShopDto? get() = list?.let { shopping.shopFor(it.id) }

    /** The open list's items as they should look now. Null while it loads. */
    val detail: ShoppingListDetail? get() = list?.let { shopping.list(it.id).value }

    /** How many are left to buy. The open list knows about changes the server doesn't have yet. */
    fun left(list: ShoppingListSummary): Int = detail?.takeIf { it.id == list.id }?.items?.size ?: list.uncheckedCount

    /** Swiped away, but not deleted yet, so it can be undone. */
    var removed by mutableStateOf<List<ShoppingItemDto>>(emptyList())
        private set

    private var ticked by mutableStateOf<List<Lingering>>(emptyList())

    /** Just ticked, so still in their places. */
    private val lingering: List<Lingering> by derivedStateOf {
        // One that was ticked before the server had heard of it has a new id by now.
        ticked.map { (item, above) -> Lingering(item.copy(id = shopping.realId(item.id)), above.map(shopping::realId)) }
    }

    /** What's left to buy plus what was just ticked, less what was just swiped away. */
    val shown: List<ShoppingItemDto> by derivedStateOf {
        val gone = removed.map { it.id }.toSet()
        detail?.items.orEmpty().withLingering(lingering).filter { it.id !in gone }
    }

    /** What was bought lately, less what's still shown on the list or has just been removed. */
    val recent: List<ShoppingItemDto> by derivedStateOf {
        val elsewhere = (lingering.map { it.item } + removed).map { it.id }.toSet()
        detail?.recent.orEmpty().filter { it.id !in elsewhere }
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

    init {
        viewModelScope.launch {
            launch { refresh() }
            shopping.changes.conflate().collect { refresh() }
        }
    }

    /** Fetches everything again. Safe to call at any time. */
    private suspend fun refresh() = coroutineScope {
        launch { fetchedSuggestions.refresh() }
        // Which list to fetch, and in what order, depends on these two.
        listOf(launch { fetchedShops.refresh() }, launch { fetchedLists.refresh() }).joinAll()
        list?.let { shopping.list(it.id).refresh() }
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
        shopping.chooseShop(open.id, id)
        viewModelScope.launch { refresh() }
    }

    // Changing

    fun isTicked(item: ShoppingItemDto) = shopping.realId(item.id).let { id -> detail?.items.orEmpty().none { it.id == id } }

    /** Ticks an item off, or puts it back. It stays in its place until [settle]. */
    fun toggle(item: ShoppingItemDto) {
        val tick = !isTicked(item)
        if (lingering.none { it.item.id == item.id }) {
            val place = shown.indexOfFirst { it.id == item.id }
            if (place >= 0) ticked = ticked + Lingering(item, shown.take(place).map { it.id })
        }
        if (tick) shopping.check(item, shop?.id) else shopping.uncheck(item)
        touched()
    }

    private var settling: Job? = null

    /** Someone has just touched the list. Ticked items only leave once nobody has for a while, so rows never move under a finger. */
    fun touched() {
        settling?.cancel()
        if (ticked.isEmpty()) return
        settling = viewModelScope.launch {
            delay(LINGER)
            settle()
        }
    }

    private fun settle() {
        ticked = emptyList()
    }

    private var deleting: Job? = null

    /** Takes an item off the list without buying it. It can be undone until [deleteRemoved]. */
    fun remove(item: ShoppingItemDto) {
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
        // Take them off the list before showing its rows again, or they'd flash back.
        removed.forEach(shopping::delete)
        removed = emptyList()
    }

    val newItem = NewItem(saved, { suggestions }, ::add)

    private fun add(input: ShoppingItemInput) {
        val open = list ?: return
        val typed = input.name?.let { Typed(it.trim(), input.amount, input.unit) } ?: roughParse(input.text.orEmpty())
        val row = input.toItem(open.id, typed.name).copy(
            amount = typed.amount,
            unit = typed.unit,
            categoryId = input.categoryId ?: suggestions.find { sameItemName(typed.name, it.name) }?.categoryId,
        )
        shopping.add(input, row)
    }

    /** The item whose details are open. */
    var editing by mutableStateOf<ItemForm?>(null)
        private set
    val saving = action()

    private val fetchedAisles = watch(aisleRepository.all())

    /** Null until they've loaded. Without them the aisle can't be changed, but everything else can. */
    val aisles: List<CategoryDto>? get() = fetchedAisles.value

    fun edit(item: ShoppingItemDto) {
        saving.clearError()
        editing = ItemForm(item)
    }

    fun stopEditing() {
        editing = null
    }

    fun save(form: ItemForm) = saving.run {
        shopping.edit(form.item, form.patch(), aisles?.find { it.id == form.aisleId }?.name)
        if (editing == form) stopEditing()
    }

    /** The last answer in "Check if needed", while it can be undone. */
    var lastAnswer by mutableStateOf<Answer?>(null)
        private set

    /** Answers "Check if needed": what's [needed] joins the things to buy, and what's already at home comes off. */
    fun answer(item: ShoppingItemDto, needed: Boolean) {
        if (needed) shopping.setCheckIfNeeded(item, false) else shopping.delete(item)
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
        if (needed) return shopping.setCheckIfNeeded(item, true)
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
        shopping.add(input, item.copy(id = temporaryId()))
    }

    fun clearRecent() {
        list?.let { shopping.clearBought(it.id) }
    }
}
