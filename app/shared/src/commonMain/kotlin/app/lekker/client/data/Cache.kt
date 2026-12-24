package app.lekker.client.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the pages have fetched, kept while the household is open so coming back to a page is instant. */
class Cache(@PublishedApi internal val api: LekkerApi, private val session: Session, internal val live: LiveUpdates, internal val scope: AppScope) {
    private val entries = mutableMapOf<String, Cached<*>>()

    /** The account and household that [entries] belongs to. */
    private var owner: Pair<Long, Long>? = null

    internal val sending = Mutex()

    /** Counts the changes the server has answered, to spot an answer fetched before the latest one. */
    internal var answered = 0

    /** What a GET of [path] answers, which may be different once [topic] changes. Always ask for the same type at the same path. */
    inline fun <reified T : Any> of(path: String, topic: String): Cached<T> = entry(path, topic) { api.get<T>(path) }

    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> entry(path: String, topic: String, fetch: suspend () -> T): Cached<T> {
        val now = (session.state.value as? SessionState.SignedIn)?.let { it.me.id to it.household.id }
        if (now != owner) entries.clear()
        owner = now
        return entries.getOrPut(path) { Cached(this, topic, fetch) } as Cached<T>
    }
}

/**
 * Something the server knows. [value] is its last answer with any changes still on their way laid on top.
 * Changes are sent one at a time, in order, and one that fails is simply taken off again.
 */
class Cached<T : Any>(private val cache: Cache, topic: String, private val fetch: suspend () -> T) {
    private var fetched by mutableStateOf<T?>(null)
    private var edits by mutableStateOf(emptyList<(T) -> T>())

    /** Null until it has been fetched once. */
    val value: T? by derivedStateOf { fetched?.let { edits.fold(it) { value, edit -> edit(value) } } }

    /** What went wrong with the last fetch or change. */
    var error by mutableStateOf<String?>(null)
        private set

    private val refreshing = Mutex()

    /** Fetches it again. Safe to call at any time. */
    suspend fun refresh() = refreshing.withLock {
        try {
            do {
                val before = cache.answered
                val fresh = fetch()
                // Otherwise it's out of date already: showing it would undo a change on screen.
                val current = before == cache.answered
                if (current) fetched = fresh
            } while (!current)
            error = null
        } catch (e: ApiException) {
            error = e.message
        }
    }

    /** Shared, so it's only fetched once however many view models are watching. */
    private val updates = cache.live.changes(topic).conflate().onEach { refresh() }.shareIn(cache.scope, SharingStarted.WhileSubscribed())

    /** Fetches it now, and again whenever it may have changed. Runs until cancelled. */
    suspend fun keepFresh(): Unit = coroutineScope {
        launch { refresh() }
        updates.collect()
    }

    /**
     * Shows [edit] now and runs [send] to make it so. The page doesn't have to stay open for it to finish.
     * [edit] has to give the same answer when the change is already in there.
     */
    fun change(edit: (T) -> T, send: suspend () -> Unit) {
        edits = edits + edit
        cache.scope.launch {
            val failure = cache.sending.withLock {
                try {
                    send()
                    cache.answered++
                    fetched = fetched?.let(edit)
                    null
                } catch (e: ApiException) {
                    e.message
                } finally {
                    edits = edits - edit
                }
            }
            refresh()
            if (failure != null) error = failure
        }
    }
}

/** Keeps one thing fresh at a time, for a page that moves on to others. */
class Watcher<T : Any>(private val scope: CoroutineScope) {
    private var job: Job? = null
    var current by mutableStateOf<Cached<T>?>(null)
        private set

    /** Moves on to [cached], or to nothing. */
    fun watch(cached: Cached<T>?) {
        if (cached === current) return
        job?.cancel()
        current = cached
        job = cached?.let { scope.launch { it.keepFresh() } }
    }
}

/** Stops when the view model is cleared. */
fun <T : Any> ViewModel.watcher() = Watcher<T>(viewModelScope)

/** Keeps [cached] fresh until the view model is cleared, and gives it back. */
fun <T : Any> ViewModel.watch(cached: Cached<T>): Cached<T> {
    viewModelScope.launch { cached.keepFresh() }
    return cached
}
