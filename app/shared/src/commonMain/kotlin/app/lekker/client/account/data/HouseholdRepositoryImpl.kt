package app.lekker.client.account.data

import app.lekker.client.account.domain.HouseholdRepository
import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.domain.Session
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.InviteRequest
import app.lekker.household.UpdateHouseholdRequest

private const val TOPIC = "household"

/** The part of the server's API about the open household. */
class HouseholdRepositoryImpl(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates, private val session: Session) : HouseholdRepository {
    override fun open(): Cached<HouseholdDetail> = cache.of("/api/household", TOPIC)

    override suspend fun edit(change: UpdateHouseholdRequest) {
        api.patch<Unit, UpdateHouseholdRequest>("/api/household", change)
        changed()
    }

    override suspend fun removeMember(userId: Long) {
        api.delete("/api/household/members/$userId")
        changed()
    }

    override suspend fun invite(singleUse: Boolean): Invite = api.post("/api/household/invites", InviteRequest(singleUse))

    /** Its name and units are part of who's signed in too, so both are fetched again. */
    private suspend fun changed() {
        session.refresh()
        live.changed(TOPIC)
    }
}
