package app.lekker.sync

import app.lekker.auth.Ctx
import app.lekker.auth.ctx
import app.lekker.core.ApiError
import app.lekker.core.actingAt
import app.lekker.core.badRequest
import app.lekker.core.now
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.isSuccess
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.ApplicationSendPipeline
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.util.AttributeKey
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Duration

/** The change's id, made on the phone. The same id is only ever applied once. */
const val CHANGE_ID = "Idempotency-Key"

/** How many milliseconds ago the change was made. An age, not a time, so a phone with a wrong clock doesn't matter. */
const val CHANGE_AGE = "Lekker-Change-Age"

/** The household the change was made in. It's turned away if the user has switched to another one since. */
const val CHANGE_HOUSEHOLD = "Lekker-Household"

private class Change(val ctx: Ctx, val id: String, var answered: Boolean = false)

private val changeKey = AttributeKey<Change>("lekker.change")

/**
 * Lets any write be queued on a phone and sent later. With a [CHANGE_ID] header a request is applied
 * once however often it's sent, and with [CHANGE_AGE] everything it records gets the time it was really made.
 */
fun Application.queuedChanges(sync: SyncService) {
    intercept(ApplicationCallPipeline.Plugins) {
        val id = call.request.headers[CHANGE_ID] ?: return@intercept
        if (call.request.httpMethod in setOf(HttpMethod.Get, HttpMethod.Head)) return@intercept
        if (id.length !in 8..100) badRequest("Bad $CHANGE_ID")
        // Signing in comes first, on the real clock: an old change mustn't bring back an expired session.
        val ctx = call.ctx()
        val household = call.request.headers[CHANGE_HOUSEHOLD]?.toLongOrNull()
        if (household != null && household != ctx.householdId) {
            throw ApiError(HttpStatusCode.PreconditionFailed, "That was for another household")
        }
        when (val received = sync.receive(ctx.userId, id)) {
            Received.InProgress -> throw ApiError(HttpStatusCode.ServiceUnavailable, "Still working on it")
            is Received.Applied -> {
                val status = HttpStatusCode.fromValue(received.status)
                if (received.body == null) call.respond(status) else call.respondText(received.body, ContentType.Application.Json, status)
                finish()
            }
            Received.New -> {
                val change = Change(ctx, id)
                call.attributes.put(changeKey, change)
                val age = (call.request.headers[CHANGE_AGE]?.toLongOrNull() ?: 0).coerceIn(0, Duration.ofDays(CHANGES_KEPT_DAYS).toMillis())
                try {
                    if (age > 0) actingAt(now().minus(Duration.ofMillis(age))) { proceed() } else proceed()
                } finally {
                    if (!change.answered) withContext(NonCancellable) { sync.failed(ctx.userId, id) }
                }
            }
        }
    }

    // Kept before it's sent, so there's never a moment when the phone could ask again and not find it.
    sendPipeline.intercept(ApplicationSendPipeline.Render) {
        val change = context.attributes.getOrNull(changeKey) ?: return@intercept
        val content = subject as? OutgoingContent ?: return@intercept
        val status = content.status ?: context.response.status() ?: HttpStatusCode.OK
        if (change.answered || !status.isSuccess()) return@intercept
        // A new API key is only ever shown once, so it isn't kept here either.
        val body = if (context.request.path() == "/api/tokens") null else (content as? OutgoingContent.ByteArrayContent)?.bytes()
            ?.decodeToString()?.ifEmpty { null }
        sync.applied(change.ctx.userId, change.id, status.value, body)
        change.answered = true
    }
}
