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
import app.lekker.client.offline.Change
import app.lekker.client.offline.SavedFiles
import app.lekker.client.offline.changesIn
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.serializer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** What the pages of one household have fetched, kept so coming back to a page is instant, and works offline. */
class Cache(private val lekker: Lekker) {
    private val entries = mutableMapOf<String, Cached<*>>()

    /** Whose data this is. */
    val owner = lekker.session.owner

    internal val scope get() = lekker.scope
    internal val outbox get() = lekker.outbox
    internal val sending = Mutex()

    init {
        outbox.onAnswered = { change -> entries.values.forEach { it.keep(change) } }
    }

    /** What a GET of [path] answers. Always ask for the same type at the same path. */
    inline fun <reified T : Any> of(path: String): Cached<T> = entry(path, serializer<T>()) { api.get<T>(path) }

    @PublishedApi
    internal val api get() = lekker.api

    /** What [fetch] gets, known as [path]. It's only saved on the phone if there's a [serializer]. */
    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> entry(path: String, serializer: KSerializer<T>? = null, fetch: suspend () -> T): Cached<T> =
        entries.getOrPut(path) { Cached(this, path, serializer, fetch) } as Cached<T>

    private fun fileName(path: String) = "$SAVED${owner?.userId}-${owner?.householdId}-${path.encodeURLParameter()}"

    internal fun <T> read(path: String, serializer: KSerializer<T>): T? = lekker.files.read(fileName(path))?.let {
        try {
            lekkerJson.decodeFromString(serializer, it.substringAfter('\n'))
        } catch (_: SerializationException) {
            null // Saved by a version of the app with a different shape.
        }
    }

    internal fun <T> write(path: String, serializer: KSerializer<T>, value: T) {
        // A slow answer mustn't leave anything behind after signing out.
        if (owner == null || lekker.session.owner != owner) return
        val now = Clock.System.now().toEpochMilliseconds()
        scope.launch(lekker.files.background) {
            lekker.files.write(fileName(path), "$now\n" + lekkerJson.encodeToString(serializer, value))
        }
    }
}

private const val SAVED = "saved-"
private val KEPT = 30.days

/** Clears out answers nobody has looked at for a while, or [all] of them. */
internal fun SavedFiles.tidy(all: Boolean) {
    val oldest = (Clock.System.now() - KEPT).toEpochMilliseconds()
    names().filter { it.startsWith(SAVED) }.forEach { name ->
        val savedAt = if (all) null else read(name)?.substringBefore('\n')?.toLongOrNull()
        if (savedAt == null || savedAt < oldest) delete(name)
    }
}

/**
 * Something the server knows. [value] is its last answer with any changes still on their way laid on top: those in the
 * outbox, and those made with [change], which are sent one at a time and simply taken off again if they fail.
 */
class Cached<T : Any>(private val cache: Cache, path: String, private val serializer: KSerializer<T>?, private val fetch: suspend () -> T) {
    private val name = path
    private val show = changesIn<T>(path)
    private var fetched by mutableStateOf(serializer?.let { cache.read(path, it) })
    private var edits by mutableStateOf(emptyList<(T) -> T>())

    /** True when [value] is only what the phone remembers from the last time the app was open. */
    var isOld by mutableStateOf(fetched != null)
        private set

    /** Null until it has been fetched once. */
    val value: T? by derivedStateOf {
        val start = fetched ?: return@derivedStateOf null
        val withWaiting = if (show == null) start else cache.outbox.waiting(cache.owner).fold(start) { value, w -> show(value, w.change) }
        edits.fold(withWaiting) { value, edit -> edit(value) }
    }

    /** What went wrong with the last fetch or change. Having no connection only counts while there's nothing to show. */
    var error by mutableStateOf<String?>(null)
        private set

    private val refreshing = Mutex()

    /** Counts the changes made with [change] that the server has answered. */
    private var answered = 0

    /** Fetches it again. Safe to call at any time. */
    suspend fun refresh() = refreshing.withLock {
        try {
            do {
                val before = answered to cache.outbox.answered
                val fresh = fetch()
                // Otherwise it's out of date already: showing it would undo a change on screen.
                val current = before == answered to cache.outbox.answered
                if (current) {
                    keep(fresh)
                    isOld = false
                }
            } while (!current)
            error = null
        } catch (e: ApiException) {
            error = e.message.takeIf { e !is OfflineException || fetched == null }
        }
    }

    private fun keep(value: T) {
        if (value == fetched && !isOld) return // An old one is saved again, so it counts as looked at today.
        fetched = value
        if (serializer != null) cache.write(name, serializer, value)
    }

    /** Makes [change] part of what was fetched, now the server has it. */
    internal fun keep(change: Change) {
        val before = fetched ?: return
        if (show != null) keep(show(before, change))
    }

    /**
     * Shows [edit] now and runs [send] to make it so. The page doesn't have to stay open for it to finish, but it does
     * need a connection: the outbox is for changes that can wait.
     * [edit] has to give the same answer when the change is already in there.
     */
    fun change(edit: (T) -> T, send: suspend () -> Unit) {
        edits = edits + edit
        cache.scope.launch {
            val failure = cache.sending.withLock {
                try {
                    send()
                    answered++
                    fetched?.let { keep(edit(it)) }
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
