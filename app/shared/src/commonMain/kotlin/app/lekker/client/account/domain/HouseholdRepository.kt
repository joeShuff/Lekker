package app.lekker.client.account.domain

import app.lekker.client.domain.Fetched
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.UpdateHouseholdRequest

/** The open household. */
interface HouseholdRepository {
    fun open(): Fetched<HouseholdDetail>

    suspend fun edit(change: UpdateHouseholdRequest)

    /** Takes someone out of it, which may be the person who's signed in. */
    suspend fun removeMember(userId: Long)

    /** For one person, or for anyone who has it until it runs out. */
    suspend fun invite(singleUse: Boolean): Invite
}
