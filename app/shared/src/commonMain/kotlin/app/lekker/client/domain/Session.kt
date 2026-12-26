package app.lekker.client.domain

import app.lekker.auth.HouseholdSummary
import app.lekker.auth.MeResponse
import app.lekker.household.HouseholdFeatures
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** How far someone has got with signing in. Decides which screen the app shows. */
sealed interface SessionState {
    data object NeedsServer : SessionState
    data class SignedOut(val server: String) : SessionState
    data class NeedsHousehold(val me: MeResponse) : SessionState
    data class SignedIn(val me: MeResponse, val household: HouseholdSummary) : SessionState
}

/** Which parts of Lekker the open household uses. Ones that are off are hidden, though the server still answers for them. */
val Session.features: HouseholdFeatures get() = (state.value as? SessionState.SignedIn)?.household?.features ?: HouseholdFeatures()

/** Someone, with the household they have open. */
@Serializable
data class Owner(val server: String, val userId: Long, val householdId: Long)

/** Signing in and out, and which household is open. Every change to who is signed in goes through here. */
interface Session {
    val state: StateFlow<SessionState>

    /** Who is signed in, with which household. Null while either is missing. */
    val owner: Owner?

    /** The server's address, for links to the web app. */
    val server: String?

    /** Remembers the Lekker server at [address], once it has answered. */
    suspend fun connect(address: String)

    fun changeServer()

    suspend fun signIn(email: String, password: String)

    suspend fun register(name: String, email: String, password: String, inviteCode: String)

    suspend fun createHousehold(name: String)

    suspend fun joinHousehold(code: String)

    suspend fun switchHousehold(id: Long)

    /** Fetches the account again, as a household may have been renamed or left. Keeps the saved one when offline. */
    suspend fun refresh()

    /** Signs every other device out too. This one carries on with a new session. */
    suspend fun changePassword(current: String, new: String)

    /** Signs out on this phone even when the server can't be told. */
    suspend fun signOut()
}
