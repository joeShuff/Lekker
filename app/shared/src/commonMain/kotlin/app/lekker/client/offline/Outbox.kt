package app.lekker.client.offline

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.data.ApiException
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Owner
import app.lekker.client.data.Session
import app.lekker.client.data.lekkerJson
import io.ktor.http.HttpStatusCode
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer

private const val FILE = "outbox.json"

/** After this long without an answer the screen carries on, and the change is sent in the background. */
private val PATIENCE = 4.seconds

/** How often to try again while something is waiting and the app is open. */
private val RETRY = 3.seconds

/** How often the server can fail on a change before it's given up on, so the ones behind it get their turn. */
private const val MAX_ATTEMPTS = 3
private const val IDS_KEPT = 200

/** A change the server doesn't have yet. */
@Serializable
data class Waiting(
    /** Sent along, so the server applies it once however often it's sent. */
    val id: String,
    val owner: Owner,
    /** When it was made, in milliseconds by this phone's clock. */
    val at: Long,
    val change: Change,
)

/** A change the server turned down after the person had moved on. */
@Serializable
data class Failed(val owner: Owner, val label: String, val reason: String)

@Serializable
private data class Contents(
    val waiting: List<Waiting> = emptyList(),
    val failed: List<Failed> = emptyList(),
    /** The server's ids by temporary id, for changes to things that were added offline. */
    val ids: Map<Long, Long> = emptyMap(),
)

/**
 * Changes on their way to the server. Each one is kept on the phone and shown on screen first, then sent, strictly in
 * order. Without a connection it stays here, also when the app is closed, until Lekker can be reached.
 *
 * Changes belong to whoever made them, in the household they were in, and wait until that's open again.
 */
class Outbox(
    private val api: LekkerApi,
    private val session: Session,
    private val live: LiveUpdates,
    private val files: SavedFiles,
    private val scope: CoroutineScope,
) {
    private var contents by mutableStateOf(read())

    /** The changes to show on top of what the server says. */
    fun waiting(owner: Owner?): List<Waiting> = contents.waiting.filter { it.owner == owner }

    fun failed(owner: Owner?): List<Failed> = contents.failed.filter { it.owner == owner }

    fun dismissFailed(owner: Owner?) = update { it.copy(failed = it.failed.filter { failed -> failed.owner != owner }) }

    /** The id something has now, as it may have been added while [id] was still temporary. */
    fun realId(id: Long): Long = contents.ids[id] ?: id

    /** Counts the changes the server has answered, to spot data fetched before the latest one. */
    internal var answered = 0
        private set

    /** Makes a change part of the data already fetched, at the moment it stops waiting. */
    internal var onAnswered: (Change) -> Unit = {}

    /** Screens waiting for an answer, by change id. */
    private val callers = mutableMapOf<String, CompletableDeferred<JsonElement?>>()
    private val attempts = mutableMapOf<String, Int>()

    /** Makes a change now and sends it when it can be. If it's turned down, [failed] says so. */
    fun send(change: Change) {
        add(change)
        scope.launch { flush() }
    }

    /**
     * Makes a change, and waits a moment for the server's answer. Null when that will have to come later.
     * Throws an [ApiException] when it's turned down straight away.
     */
    suspend fun save(change: Change): JsonElement? {
        val waiting = add(change)
        val answer = CompletableDeferred<JsonElement?>()
        callers[waiting.id] = answer
        val patience = if (api.reachable) PATIENCE else 0.seconds
        scope.launch { flush() }
        try {
            return withTimeoutOrNull(patience) { answer.await() }
        } finally {
            callers -= waiting.id
        }
    }

    private fun add(change: Change): Waiting {
        val owner = session.owner ?: throw ApiException("Sign in first")
        val now = Clock.System.now().toEpochMilliseconds()
        // A screen may still have the temporary id of something that has since been saved.
        val waiting = Waiting(newId(), owner, now, change.withIds(contents.ids))
        update { it.copy(waiting = it.waiting + waiting) }
        return waiting
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun newId() = Uuid.random().toHexString()

    /** Keeps trying for as long as it runs, which is while the app is on screen. */
    suspend fun run(): Nothing {
        while (true) {
            flush()
            delay(RETRY)
        }
    }

    private var sending = false

    /** Sends what's waiting, oldest first, until it's all gone or it has to wait. */
    internal suspend fun flush() {
        if (sending) return // Whoever is sending will get to the new ones too.
        sending = true
        val before = answered
        try {
            while (true) {
                val next = waiting(session.owner).firstOrNull() ?: break
                if (!deliver(next)) {
                    // The rest goes later, so no screen needs to wait for it.
                    callers.values.forEach { it.complete(null) }
                    break
                }
            }
        } finally {
            sending = false
        }
        if (answered != before) listOf("shopping", "stock", "plan").forEach(live::changed)
    }

    /** Sends one change. False if it has to stay where it is. */
    private suspend fun deliver(waiting: Waiting): Boolean {
        val age = Clock.System.now().toEpochMilliseconds() - waiting.at
        val answer = try {
            api.deliver(waiting.change.request(), waiting.id, waiting.owner.householdId, age)
        } catch (e: ApiException) {
            return turnedDown(waiting, e)
        }
        attempts -= waiting.id
        val ids = if (answer == null || waiting.change.added.isEmpty()) emptyMap() else try {
            waiting.change.realIds(answer)
        } catch (_: IllegalArgumentException) {
            emptyMap() // A newer server's answer. Fetching everything again brings the right ids.
        }
        settle {
            it.copy(
                waiting = it.waiting.filter { w -> w.id != waiting.id }.map { w -> w.copy(change = w.change.withIds(ids)) },
                ids = (it.ids + ids).entries.toList().takeLast(IDS_KEPT).associate { (from, to) -> from to to },
            )
        }
        onAnswered(waiting.change.withIds(ids))
        callers[waiting.id]?.complete(answer)
        return true
    }

    private fun turnedDown(waiting: Waiting, error: ApiException): Boolean {
        val status = error.status ?: return false
        val caller = callers[waiting.id]
        when {
            // Signed out, or in another household since: it waits until that's put right.
            status == HttpStatusCode.Unauthorized -> return false
            status == HttpStatusCode.PreconditionFailed -> {
                scope.launch { session.refresh() }
                return false
            }
            status == HttpStatusCode.RequestTimeout || status == HttpStatusCode.TooManyRequests || (status.value >= 500 && caller == null) -> {
                val tried = (attempts[waiting.id] ?: 0) + 1
                attempts[waiting.id] = tried
                if (tried < MAX_ATTEMPTS) return false
            }
        }
        attempts -= waiting.id
        // Changes to something that was never added can't work either.
        val dropped = contents.waiting.filter { it == waiting || it.change.needs(waiting.change) }
        // Someone else deleted it first, which settles it: there's nothing left to change.
        val gone = status == HttpStatusCode.NotFound && waiting.change.added.isEmpty()
        settle {
            it.copy(
                waiting = it.waiting - dropped.toSet(),
                failed = if (caller != null || gone) it.failed
                else it.failed + Failed(waiting.owner, waiting.change.label, error.message.orEmpty()),
            )
        }
        dropped.forEach { callers[it.id]?.completeExceptionally(error) }
        return true
    }

    private fun settle(change: (Contents) -> Contents) {
        answered++
        update(change)
    }

    private fun update(change: (Contents) -> Contents) {
        contents = change(contents)
        files.write(FILE, lekkerJson.encodeToString(contents))
    }

    private fun read(): Contents = try {
        files.read(FILE)?.let { lekkerJson.decodeFromString<Contents>(it) }
    } catch (_: SerializationException) {
        null
    } ?: Contents()
}

/** Makes a change and gives back the server's answer, or [likely] when that will have to come later. */
suspend inline fun <reified T> Outbox.save(change: Change, likely: T): T = save(change)?.let { readAnswer(serializer<T>(), it) } ?: likely

@PublishedApi
internal fun <T> readAnswer(serializer: KSerializer<T>, answer: JsonElement): T? = try {
    lekkerJson.decodeFromJsonElement(serializer, answer)
} catch (_: SerializationException) {
    null
}
