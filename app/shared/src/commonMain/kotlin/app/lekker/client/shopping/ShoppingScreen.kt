package app.lekker.client.shopping

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.lekker.client.LocalLekker
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_basket
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_chevron_down
import app.lekker.client.resources.ic_chevron_up
import app.lekker.client.resources.ic_hand
import app.lekker.client.resources.ic_settings
import app.lekker.client.resources.ic_sparkles
import app.lekker.client.resources.ic_store
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.Picker
import app.lekker.client.ui.theme.link
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import org.jetbrains.compose.resources.painterResource

/** How long a removal can be undone. */
private const val UNDO_MS = 6_000L

/** Ticked items stay where they are until the list has been left alone for this long. */
private const val LINGER_MS = 10_000L

/** What to buy: one list at a time, by aisle or in the order you walk round a shop. */
@Composable
fun ShoppingScreen(store: ShoppingStore, unitSystem: String) {
    val lekker = LocalLekker.current
    val browser = LocalUriHandler.current
    var editing by remember { mutableStateOf<ShoppingItemDto?>(null) }

    LaunchedEffect(store) { store.refresh() }
    LaunchedEffect(store) { lekker.live.changes("shopping").conflate().collect { store.refresh() } }
    LaunchedEffect(store.removed) {
        if (store.removed.isNotEmpty()) {
            delay(UNDO_MS)
            store.deleteRemoved()
        }
    }
    // Leaving the page or the app deletes them straight away, so a removal is never forgotten.
    LifecycleStartEffect(store) { onStopOrDispose { store.deleteRemoved() } }

    Page(
        title = {
            val lists = store.lists.orEmpty()
            fun label(list: ShoppingListSummary) = list.name + if (list.uncheckedCount > 0) " (${list.uncheckedCount})" else ""
            if (lists.size > 1) {
                Picker(
                    label = "List",
                    current = store.list?.let(::label).orEmpty(),
                    options = lists,
                    name = ::label,
                    onSelect = { store.chooseList(it.id) },
                )
            } else {
                Text(store.list?.name ?: "Shopping")
            }
        },
        actions = {
            // Managing lists and shops isn't in the app yet.
            IconButton({ lekker.session.server?.let { browser.openUri("$it/shopping/manage") } }) {
                Icon(painterResource(Res.drawable.ic_settings), "Lists and shops", tint = MaterialTheme.colorScheme.link)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 672.dp).fillMaxSize()) {
                QuickAdd(store, Modifier.padding(horizontal = 16.dp))
                when {
                    store.detail != null -> key(store.list?.id) { Items(store, unitSystem, onEdit = { editing = it }) }
                    store.error != null -> ErrorText(store.error, Modifier.padding(16.dp))
                    else -> CircularProgressIndicator(Modifier.padding(32.dp).align(Alignment.CenterHorizontally))
                }
            }
            if (store.removed.isNotEmpty()) UndoBar(store, Modifier.align(Alignment.BottomCenter))
        }
    }

    editing?.let { item -> ItemSheet(store, item, onClose = { editing = null }) }
}

@Composable
private fun Items(store: ShoppingStore, unitSystem: String, onEdit: (ShoppingItemDto) -> Unit) {
    val detail = store.detail ?: return
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyUrgent by rememberSaveable { mutableStateOf(false) }
    var showRecent by rememberSaveable { mutableStateOf(false) }
    // The last answer in "Check if needed", while it can be undone.
    var lastAnswer by remember { mutableStateOf<Answer?>(null) }

    val tags = detail.items.flatMap { it.tags }.distinct().sorted()
    val urgent = detail.items.count { it.priority == "urgent" }
    // A filter whose chip has gone would hide everything with no way back.
    val activeTag = tag?.takeIf { it in tags }
    val urgentFilter = onlyUrgent && urgent > 0
    val matching = store.shown.filter { (activeTag == null || activeTag in it.tags) && (!urgentFilter || it.priority == "urgent") }
    val (toCheck, toBuy) = matching.partition { it.checkIfNeeded }
    val groups = if (detail.learnedOrder) mapOf(null to toBuy) else toBuy.groupBy { it.categoryName ?: "Other" }

    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(store.lingering, touches) {
        if (store.lingering.isNotEmpty()) {
            delay(LINGER_MS)
            store.settle()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touches++
            }
        },
        // Room at the end for the undo bar.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 72.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (store.shops.isNotEmpty()) item(key = "shop") { ShopPicker(store, detail.learnedOrder) }
        if (tags.isNotEmpty() || urgent > 0) {
            item(key = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (urgent > 0) FilterChip(urgentFilter, { onlyUrgent = !urgentFilter }, { Text("Urgent ($urgent)") })
                    tags.forEach { t -> FilterChip(t == activeTag, { tag = t.takeIf { it != activeTag } }, { Text("#$t") }) }
                }
            }
        }
        if (store.error != null) item(key = "error") { ErrorText(store.error) }
        if (toCheck.isNotEmpty() || lastAnswer != null) {
            item(key = "check") {
                CheckIfNeeded(toCheck, unitSystem, lastAnswer, onEdit, onAnswer = { answer ->
                    store.answer(answer.item, answer.needed)
                    lastAnswer = answer
                }, onUndo = { answer ->
                    store.undoAnswer(answer.item, answer.needed)
                    lastAnswer = null
                }, onUndoOver = { lastAnswer = null })
            }
        }
        if (toBuy.isEmpty()) {
            if (toCheck.isEmpty()) item(key = "empty") { Empty(if (detail.items.isEmpty()) "All done" else "Nothing matches") }
        } else {
            if (!store.hintSeen) item(key = "hint") { GestureHint(store::hideHint) }
            items(groups.entries.toList(), key = { "aisle ${it.key}" }) { (aisle, items) ->
                Aisle(aisle, items) { item ->
                    ItemRow(
                        item,
                        ticked = store.isTicked(item),
                        unitSystem = unitSystem,
                        showAisle = detail.learnedOrder,
                        onToggle = { store.toggle(item) },
                        onEdit = { onEdit(item) },
                        onRemove = {
                            store.hideHint()
                            store.remove(item)
                        },
                    )
                }
            }
        }
        if (store.recent.isNotEmpty()) {
            item(key = "recent") { Recent(store.recent, showRecent, { showRecent = !showRecent }, store::clearRecent, store::toggle) }
        }
    }
}

@Composable
private fun ShopPicker(store: ShoppingStore, learnedOrder: Boolean) {
    fun label(shop: ShopDto?) = if (shop == null) "Not at a shop (group by aisle)" else "Shopping at ${shop.name}"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(Res.drawable.ic_store), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Picker(
                label = "Shop",
                current = label(store.shop),
                options = listOf(null) + store.shops,
                name = ::label,
                onSelect = { store.chooseShop(it?.id) },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val shop = store.shop
        if (learnedOrder && shop != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(painterResource(Res.drawable.ic_sparkles), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.link)
                Text(
                    "In the order you usually shop at ${shop.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.link,
                )
            }
        }
    }
}

/** A group of rows on one card, with its aisle's name above. */
@Composable
private fun Aisle(name: String?, items: List<ShoppingItemDto>, row: @Composable (ShoppingItemDto) -> Unit) {
    Column {
        if (name != null) {
            Text(
                name.uppercase(),
                Modifier.padding(start = 4.dp, bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RowCard(items, row)
    }
}

@Composable
private fun RowCard(items: List<ShoppingItemDto>, row: @Composable (ShoppingItemDto) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            items.forEachIndexed { index, item ->
                key(item.id) {
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    row(item)
                }
            }
        }
    }
}

@Composable
private fun Recent(items: List<ShoppingItemDto>, open: Boolean, onOpen: () -> Unit, onClear: () -> Unit, onPutBack: (ShoppingItemDto) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LinkButton(
                "Recently bought (${items.size})",
                onOpen,
                icon = if (open) Res.drawable.ic_chevron_up else Res.drawable.ic_chevron_down,
            )
            if (open) {
                Box(Modifier.weight(1f))
                LinkButton("Clear", onClear)
            }
        }
        if (open) RowCard(items) { item -> BoughtRow(item, onPutBack = { onPutBack(item) }) }
    }
}

/** Shown until the first swipe, because nothing on a row says it can be held or swiped. */
@Composable
private fun GestureHint(onDismiss: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_hand), null, Modifier.size(20.dp))
            Text(
                "Tap an item to tick it off, or swipe it left to remove it without buying it. Press and hold for the details.",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            LinkButton("Got it", onDismiss)
        }
    }
}

@Composable
private fun Empty(title: String) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp, 48.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(Res.drawable.ic_basket), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            "Add something above, or add a recipe's ingredients from the recipe page.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Sits at the bottom while a removal can still be undone. */
@Composable
private fun UndoBar(store: ShoppingStore, modifier: Modifier) {
    val removed = store.removed
    Surface(
        modifier.padding(16.dp).widthIn(max = 448.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.inverseSurface,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (removed.size == 1) "Removed ${removed[0].name}" else "Removed ${removed.size} items",
                Modifier.weight(1f),
                maxLines = 1,
                style = MaterialTheme.typography.bodyMedium,
            )
            LinkButton("Undo", store::undoRemove, color = MaterialTheme.colorScheme.inversePrimary)
        }
    }
}
