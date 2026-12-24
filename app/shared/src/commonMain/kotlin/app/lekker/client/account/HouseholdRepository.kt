package app.lekker.client.account

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Session
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.UpdateHouseholdRequest

private const val TOPIC = "household"

/** The part of the server's API about the open household. */
class HouseholdRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates, private val session: Session) {
    fun open(): Cached<HouseholdDetail> = cache.of("/api/household", TOPIC)

    suspend fun edit(change: UpdateHouseholdRequest) {
        api.patch<Unit, UpdateHouseholdRequest>("/api/household", change)
        changed()
    }

    /** Takes someone out of it, which may be the person who's signed in. */
    suspend fun removeMember(userId: Long) {
        api.delete("/api/household/members/$userId")
        changed()
    }

    suspend fun invite(): Invite = api.post("/api/household/invites", emptyMap<String, String>())

    /** Its name and units are part of who's signed in too, so both are fetched again. */
    private suspend fun changed() {
        session.refresh()
        live.changed(TOPIC)
    }
}
