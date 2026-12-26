package app.lekker.core

import kotlinx.serialization.Serializable

/** The body of every failed API call. [error] is written for people, so apps show it as it is. */
@Serializable
data class ErrorResponse(val error: String)
