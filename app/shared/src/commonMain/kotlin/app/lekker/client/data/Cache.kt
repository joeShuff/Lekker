package app.lekker.client.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.domain.AppScope
import app.lekker.client.domain.Fetched
import app.lekker.client.domain.Owner
import app.lekker.client.domain.Session
import app.lekker.client.offline.data.Change
import app.lekker.client.offline.data.Outbox
import app.lekker.client.offline.data.SavedFiles
import app.lekker.client.offline.data.changesIn
import io.ktor.http.encodeURLParameter
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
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

    /** What a GET of [path] answers, which may be different once one of the [topics] changes. Always ask for the same type at the same path. */
    inline fun <reified T : Any> of(path: String, vararg topics: String): Cached<T> = entry(path, *topics, serializer = serializer<T>()) { api.get<T>(path) }

    /** What [fetch] gets, known as [path]. It's only saved on the phone if there's a [serializer]. */
    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T : Any> entry(path: String, vararg topics: String, serializer: KSerializer<T>? = null, fetch: suspend () -> T): Cached<T> {
        val now = session.owner
        if (now != owner) entries.clear()
        owner = now
        return entries.getOrPut(path) { Cached(this, now, path, topics, serializer, fetch) } as Cached<T>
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
    topics: Array<out String>,
    private val serializer: KSerializer<T>?,
    private val fetch: suspend () -> T,
) : Fetched<T> {
    private val show = changesIn<T>(path)
    private var fetched by mutableStateOf(serializer?.let { cache.read(owner, path, it) })
    private var edits by mutableStateOf(emptyList<(T) -> T>())

    override var isOld: Boolean by mutableStateOf(fetched != null)
        private set

    override val value: T? by derivedStateOf {
        val start = fetched ?: return@derivedStateOf null
        val withWaiting = if (show == null) start else cache.outbox.waiting(owner).fold(start) { value, w -> show(value, w.change) }
        edits.fold(withWaiting) { value, edit -> edit(value) }
    }

    override var error: String? by mutableStateOf(null)
        private set

    private val refreshing = Mutex()

    /** Counts the changes made with [change] that the server has answered. */
    private var answered = 0

    override suspend fun refresh(): Unit = refreshing.withLock {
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
    private val updates = cache.live.changes(*topics).conflate().onEach { refresh() }.shareIn(cache.scope, SharingStarted.WhileSubscribed())

    override suspend fun keepFresh(): Unit = coroutineScope {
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
