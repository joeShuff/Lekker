package app.lekker.core

import io.ktor.server.application.ApplicationCall

/** A numeric path parameter such as `{id}`, or a 404 when it's missing or not a number. */
fun ApplicationCall.longParam(name: String = "id"): Long = parameters[name]?.toLongOrNull() ?: notFound()
