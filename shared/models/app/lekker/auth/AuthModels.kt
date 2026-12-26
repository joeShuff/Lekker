package app.lekker.auth

import app.lekker.household.HouseholdFeatures
import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String,
    val inviteCode: String? = null,
)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)

@Serializable
data class HouseholdSummary(
    val id: Long,
    val name: String,
    val role: String,
    val unitSystem: String,
    val features: HouseholdFeatures = HouseholdFeatures(),
    val ovenScale: String = "celsius",
)

@Serializable
data class MeResponse(
    val id: Long,
    val email: String,
    val displayName: String,
    val currentHouseholdId: Long?,
    val households: List<HouseholdSummary>,
)

@Serializable
data class AuthStatus(val registrationOpen: Boolean)
