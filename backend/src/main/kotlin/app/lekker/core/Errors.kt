package app.lekker.core

import io.ktor.http.HttpStatusCode

class ApiError(val status: HttpStatusCode, message: String) : RuntimeException(message)

fun badRequest(message: String): Nothing = throw ApiError(HttpStatusCode.BadRequest, message)
fun notFound(message: String = "Not found"): Nothing = throw ApiError(HttpStatusCode.NotFound, message)
fun forbidden(message: String = "Forbidden"): Nothing = throw ApiError(HttpStatusCode.Forbidden, message)
fun unauthorized(message: String = "Not signed in"): Nothing = throw ApiError(HttpStatusCode.Unauthorized, message)
fun conflict(message: String): Nothing = throw ApiError(HttpStatusCode.Conflict, message)
