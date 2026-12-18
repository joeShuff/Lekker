package app.lekker.auth

import kotlinx.serialization.Serializable

@Serializable
data class ApiTokenDto(val id: Long, val name: String, val createdAt: String, val lastUsedAt: String? = null)

@Serializable
data class NewApiToken(val id: Long, val name: String, val createdAt: String, val token: String)

@Serializable
data class ApiTokenInput(val name: String)
