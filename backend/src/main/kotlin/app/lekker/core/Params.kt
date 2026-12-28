package app.lekker.core

import app.lekker.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import kotlinx.serialization.SerializationException

/** A numeric path parameter such as `{id}`, or a 404 when it's missing or not a number. */
fun ApplicationCall.longParam(name: String = "id"): Long = parameters[name]?.toLongOrNull() ?: notFound()

/** A numeric query parameter such as `?shopId=3`, null when it's left out, or a 400 when it's not a number. */
fun ApplicationCall.longQuery(name: String): Long? =
    request.queryParameters[name]?.ifBlank { null }?.let { it.toLongOrNull() ?: badRequest("$name must be a number") }

/** The request's body, or [default] when nothing was sent. A 400 when it can't be read, rather than guessing what was meant. */
suspend inline fun <reified T> ApplicationCall.receiveOr(default: T): T {
    val text = receiveText().ifBlank { return default }
    return try {
        json.decodeFromString<T>(text)
    } catch (_: SerializationException) {
        badRequest("Couldn't read that request")
    }
}
