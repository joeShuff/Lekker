package app.lekker.household

import app.lekker.auth.MeResponse
import kotlinx.serialization.Serializable

val UNIT_SYSTEMS = setOf("metric", "imperial", "us")

@Serializable data class CreateHouseholdRequest(val name: String)
@Serializable data class JoinHouseholdRequest(val code: String)
@Serializable data class UpdateHouseholdRequest(val name: String? = null, val unitSystem: String? = null)
@Serializable data class Member(val userId: Long, val displayName: String, val email: String, val role: String)
@Serializable data class HouseholdDetail(val id: Long, val name: String, val unitSystem: String, val members: List<Member>)
@Serializable data class Invite(val code: String, val expiresAt: String)

/** After creating or joining a household: which one it was, and the user's updated household list. */
@Serializable data class JoinedHousehold(val householdId: Long, val me: MeResponse)
