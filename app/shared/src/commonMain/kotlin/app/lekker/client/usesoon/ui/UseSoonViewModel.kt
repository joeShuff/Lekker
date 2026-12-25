package app.lekker.client.usesoon.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.domain.Session
import app.lekker.client.domain.features
import app.lekker.client.ui.watch
import app.lekker.client.usesoon.domain.Dealt
import app.lekker.client.usesoon.domain.UseSoonRepository
import app.lekker.client.usesoon.domain.isSame
import app.lekker.client.usesoon.domain.shownWith
import app.lekker.usesoon.UseSoonItem
import app.lekker.usesoon.UseSoonMeal
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long using something up can be undone. */
private val UNDO = 6.seconds

/** What to eat first, and what to do about each thing. */
class UseSoonViewModel(private val useSoon: UseSoonRepository, private val session: Session) : ViewModel() {
    private val fetched = watch(useSoon.list())
    val error: String? get() = fetched.error

    /** Marked as used up, but not sent yet, so it can be undone. */
    var used by mutableStateOf(emptyList<UseSoonItem>())
        private set

    private val items get() = fetched.value?.items.orEmpty().shownWith(session.features).filter { item -> used.none { it.isSame(item) } }

    /** What still needs eating, soonest first. */
    val toEat: List<UseSoonItem> get() = items.filter { !it.covered }

    /** What a planned meal will use in time, by meal. */
    val covered: Map<UseSoonMeal, List<UseSoonItem>>
        get() = items.filter { it.covered }.mapNotNull { item -> item.meal?.let { it to item } }
            .groupBy({ it.first }, { it.second }).entries.sortedBy { it.key.date }.associate { it.toPair() }

    /** What they never want to see here. */
    val hidden: List<String> get() = fetched.value?.hidden.orEmpty()

    /** Whether the list is open. */
    var open by mutableStateOf(false)

    /** The one whose choices are open. A copy, so it stays put while a change to its days moves it in the list or off it. */
    var chosen by mutableStateOf<UseSoonItem?>(null)

    fun close() {
        open = false
        chosen = null
    }

    private var sending: Job? = null

    fun use(item: UseSoonItem) {
        used = used + item
        chosen = null
        sending?.cancel()
        sending = viewModelScope.launch {
            delay(UNDO)
            sendUsed()
        }
    }

    fun undo() {
        used = emptyList()
    }

    /** Also for leaving the page or the app, so nothing is forgotten. */
    fun sendUsed() {
        val done = used
        // Off the list first, or they'd flash back.
        done.forEach { useSoon.deal(it, Dealt.Used) }
        used = emptyList()
    }

    fun deal(item: UseSoonItem, how: Dealt) {
        useSoon.deal(item, how)
        chosen = null
    }

    fun changeKeepDays(days: Int) {
        val item = chosen ?: return
        chosen = item.copy(keepDays = days)
        useSoon.setKeepDays(item.keepName, days)
    }

    fun hide(item: UseSoonItem) {
        useSoon.setHidden(item.keepName, true)
        chosen = null
    }

    fun showAgain(name: String) = useSoon.setHidden(name, false)
}
