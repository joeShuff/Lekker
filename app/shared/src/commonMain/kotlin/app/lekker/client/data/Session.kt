package app.lekker.client.data

import app.lekker.auth.HouseholdSummary
import app.lekker.auth.LoginRequest
import app.lekker.auth.MeResponse
import app.lekker.auth.RegisterRequest
import app.lekker.household.CreateHouseholdRequest
import app.lekker.household.JoinHouseholdRequest
import app.lekker.household.SwitchHouseholdRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** How far someone has got with signing in. Decides which screen the app shows. */
sealed interface SessionState {
    data object NeedsServer : SessionState
    data class SignedOut(val server: String) : SessionState
    data class NeedsHousehold(val me: MeResponse) : SessionState
    data class SignedIn(val me: MeResponse, val household: HouseholdSummary) : SessionState
}

/** Someone, with the household they have open. */
@Serializable
data class Owner(val server: String, val userId: Long, val householdId: Long)

/** Signing in and out, and which household is open. Every change to who is signed in goes through here. */
class Session(private val api: LekkerApi, private val store: SessionStore) {
    private val _state = MutableStateFlow(stored())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Who is signed in, with which household. Null while either is missing. */
    val owner: Owner?
        get() = (state.value as? SessionState.SignedIn)?.let { Owner(store.server.orEmpty(), it.me.id, it.household.id) }

    /** The server's address, for links to the web app. */
    val server: String? get() = store.server

    init {
        api.onSessionEnded = ::forget
    }

    /** Remembers the Lekker server at [address], once it has answered. */
    suspend fun connect(address: String) {
        val parsed = parseServerAddress(address) ?: throw ApiException("Enter an address like lekker.example.com")
        store.server = api.findServer(parsed)
        _state.value = stored()
    }

    fun changeServer() {
        store.signOut()
        store.server = null
        _state.value = stored()
    }

    suspend fun signIn(email: String, password: String) =
        start(api.startSession("/api/auth/login", LoginRequest(email, password)))

    suspend fun register(name: String, email: String, password: String, inviteCode: String) =
        start(api.startSession("/api/auth/register", RegisterRequest(email, password, name, inviteCode.ifBlank { null })))

    suspend fun createHousehold(name: String) = update(api.post("/api/households", CreateHouseholdRequest(name)))

    suspend fun joinHousehold(code: String) = update(api.post("/api/households/join", JoinHouseholdRequest(code)))

    suspend fun switchHousehold(id: Long) = update(api.put("/api/households/current", SwitchHouseholdRequest(id)))

    /** Fetches the account again, as a household may have been renamed or left. Keeps the saved one when offline. */
    suspend fun refresh() {
        val token = store.token ?: return
        val me = try {
            api.get<MeResponse>("/api/me")
        } catch (_: ApiException) {
            return
        }
        if (store.token == token) update(me)
    }

    /** Signs out on this phone even when the server can't be told. */
    suspend fun signOut() {
        try {
            api.post<Unit, Map<String, String>>("/api/auth/logout", emptyMap())
        } catch (_: ApiException) {
            // The session on the server runs out by itself.
        } finally {
            forget()
        }
    }

    private fun start(session: Pair<String, MeResponse>) {
        val (token, me) = session
        store.signIn(token, me)
        _state.value = stored()
    }

    private fun update(me: MeResponse) {
        store.updateMe(me)
        _state.value = stored()
    }

    private fun forget() {
        store.signOut()
        _state.value = stored()
    }

    private fun stored(): SessionState {
        val server = store.server ?: return SessionState.NeedsServer
        val me = store.me
        if (store.token == null || me == null) return SessionState.SignedOut(server)
        val household = me.households.find { it.id == me.currentHouseholdId } ?: return SessionState.NeedsHousehold(me)
        return SessionState.SignedIn(me, household)
    }
}
