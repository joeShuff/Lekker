package app.lekker.client.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lekker.client.AppScope
import app.lekker.client.offline.Change
import app.lekker.client.offline.Outbox
import app.lekker.client.offline.SavedFiles
import app.lekker.client.offline.changesIn
import io.ktor.http.encodeURLParameter
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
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
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.serializer

/** What the pages of the open household have fetched, kept so coming back to a page is instant, and works offline. */
class Cache(
    @PublishedApi internal val api: LekkerApi,
    private val session: Session,
    internal val live: LiveUpdates,
    internal val scope: AppScope,
    internal val outbox: Outbox,
    private val files: SavedFiles,
) {
    private val entries = mutableMapOf<String, Cached<*>>()

    /** Whose data [entries] is. */
    private var owner: Owner? = null

    internal val sending = Mutex()

    init {
        outbox.onAnswered = { change -> entries.values.forEach { it.keep(change) } }
        scope.launch(files.background) { files.tidy(all = false) }
    }

    /** What a GET of [path] answers, which may be different once [topic] changes. Always ask for the same type at the same path. */
    inline fun <reified T : Any> of(path: String, topic: String): Cached<T> = entry(path, topic, serializer<T>()) { api.get<T>(path) }

    /** What [fetch] gets, known as [path]. It's only saved on the phone if there's a [serializer]. */
    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> entry(path: String, topic: String, serializer: KSerializer<T>? = null, fetch: suspend () -> T): Cached<T> {
        val now = session.owner
        if (now != owner) entries.clear()
        owner = now
        return entries.getOrPut(path) { Cached(this, now, path, topic, serializer, fetch) } as Cached<T>
    }

    /** Forgets everything, for when someone signs out. */
    fun clear() {
        entries.clear()
        scope.launch(files.background) { files.tidy(all = true) }
    }

    private fun fileName(owner: Owner?, path: String) = "$SAVED${owner?.userId}-${owner?.householdId}-${path.encodeURLParameter()}"

    internal fun <T> read(owner: Owner?, path: String, serializer: KSerializer<T>): T? = files.read(fileName(owner, path))?.let {
        try {
            lekkerJson.decodeFromString(serializer, it.substringAfter('\n'))
        } catch (_: SerializationException) {
            null // Saved by a version of the app with a different shape.
        }
    }

    internal fun <T> write(owner: Owner?, path: String, serializer: KSerializer<T>, value: T) {
        // A slow answer mustn't leave anything behind after signing out.
        if (owner == null || session.owner != owner) return
        val now = Clock.System.now().toEpochMilliseconds()
        scope.launch(files.background) {
            files.write(fileName(owner, path), "$now\n" + lekkerJson.encodeToString(serializer, value))
        }
    }
}

private const val SAVED = "saved-"
private val KEPT = 30.days

/** Clears out answers nobody has looked at for a while, or [all] of them. */
private fun SavedFiles.tidy(all: Boolean) {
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
class Cached<T : Any>(
    private val cache: Cache,
    /** Whose it is. */
    private val owner: Owner?,
    private val path: String,
    topic: String,
    private val serializer: KSerializer<T>?,
    private val fetch: suspend () -> T,
) {
    private val show = changesIn<T>(path)
    private var fetched by mutableStateOf(serializer?.let { cache.read(owner, path, it) })
    private var edits by mutableStateOf(emptyList<(T) -> T>())

    /** True when [value] is only what the phone remembers from the last time the app was open. */
    var isOld by mutableStateOf(fetched != null)
        private set

    /** Null until it has been fetched once. */
    val value: T? by derivedStateOf {
        val start = fetched ?: return@derivedStateOf null
        val withWaiting = if (show == null) start else cache.outbox.waiting(owner).fold(start) { value, w -> show(value, w.change) }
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
        if (serializer != null) cache.write(owner, path, serializer, value)
    }

    /** Makes [change] part of what was fetched, now the server has it. */
    internal fun keep(change: Change) {
        val before = fetched ?: return
        if (show != null) keep(show(before, change))
    }

    /** Shared, so it's only fetched once however many view models are watching. */
    private val updates = cache.live.changes(topic).conflate().onEach { refresh() }.shareIn(cache.scope, SharingStarted.WhileSubscribed())

    /** Fetches it now, and again whenever it may have changed. Runs until cancelled. */
    suspend fun keepFresh(): Unit = coroutineScope {
        launch { refresh() }
        updates.collect()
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
