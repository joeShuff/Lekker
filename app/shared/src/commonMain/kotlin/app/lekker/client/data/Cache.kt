package app.lekker.client.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.lekker.client.Lekker
import app.lekker.client.LocalLekker
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the pages of one household have fetched, kept so coming back to a page is instant. */
class Cache(private val lekker: Lekker) {
    private val entries = mutableMapOf<String, Cached<*>>()

    internal val scope get() = lekker.scope
    internal val sending = Mutex()

    /** Counts the changes the server has answered, to spot an answer fetched before the latest one. */
    internal var answered = 0

    /** What a GET of [path] answers. Always ask for the same type at the same path. */
    inline fun <reified T : Any> of(path: String): Cached<T> = entry(path) { api.get<T>(path) }

    @PublishedApi
    internal val api get() = lekker.api

    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> entry(path: String, fetch: suspend () -> T): Cached<T> =
        entries.getOrPut(path) { Cached(this, fetch) } as Cached<T>
}

/**
 * Something the server knows. [value] is its last answer with any changes still on their way laid on top.
 * Changes are sent one at a time, in order, and one that fails is simply taken off again.
 */
class Cached<T : Any>(private val cache: Cache, private val fetch: suspend () -> T) {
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

/** The open household's [Cache]. */
val LocalCache = staticCompositionLocalOf<Cache> { error("Only pages inside the tabs have a household") }

/** What a GET of [path] answers, fetched when the page opens and again whenever something under [topic] changes. */
@Composable
inline fun <reified T : Any> rememberData(path: String, topic: String): Cached<T> {
    val cache = LocalCache.current
    val cached = remember(cache, path) { cache.of<T>(path) }
    KeepFresh(cached, topic)
    return cached
}

@PublishedApi
@Composable
internal fun KeepFresh(cached: Cached<*>, topic: String) {
    val live = LocalLekker.current.live
    LaunchedEffect(cached, topic) {
        launch { cached.refresh() }
        live.changes(topic).conflate().collect { cached.refresh() }
    }
}
