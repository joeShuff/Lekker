package app.lekker.household

import kotlinx.serialization.Serializable

val UNIT_SYSTEMS = setOf("metric", "imperial", "us")

/** How oven temperatures are shown first: °C, °C in a fan oven, °F, or gas marks. */
val OVEN_SCALES = setOf("celsius", "fan", "fahrenheit", "gas")

@Serializable data class CreateHouseholdRequest(val name: String)
@Serializable data class SwitchHouseholdRequest(val householdId: Long)
@Serializable data class JoinHouseholdRequest(val code: String)
/** The parts of Lekker a household uses. Ones that are off are only hidden: their data stays and the API still works. */
@Serializable data class HouseholdFeatures(val plan: Boolean = true, val shopping: Boolean = true, val freezer: Boolean = true)
/** Turns features on or off. Ones left out stay as they are. */
@Serializable data class FeatureChanges(val plan: Boolean? = null, val shopping: Boolean? = null, val freezer: Boolean? = null)
@Serializable data class UpdateHouseholdRequest(val name: String? = null, val unitSystem: String? = null, val features: FeatureChanges? = null, val ovenScale: String? = null)
@Serializable data class Member(val userId: Long, val displayName: String, val email: String, val role: String)
@Serializable data class HouseholdDetail(val id: Long, val name: String, val unitSystem: String, val members: List<Member>, val features: HouseholdFeatures = HouseholdFeatures(), val ovenScale: String = "celsius")
/** An invite for one person, or for any number of people until it expires. */
@Serializable data class InviteRequest(val singleUse: Boolean = true)
@Serializable data class Invite(val code: String, val expiresAt: String, val singleUse: Boolean = true)
