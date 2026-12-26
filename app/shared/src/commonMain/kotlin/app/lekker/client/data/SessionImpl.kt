package app.lekker.client.data

import app.lekker.auth.ChangePasswordRequest
import app.lekker.auth.LoginRequest
import app.lekker.auth.MeResponse
import app.lekker.auth.RegisterRequest
import app.lekker.client.domain.Owner
import app.lekker.client.domain.Session
import app.lekker.client.domain.SessionState
import app.lekker.household.CreateHouseholdRequest
import app.lekker.household.JoinHouseholdRequest
import app.lekker.household.SwitchHouseholdRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Signs in on the server, and remembers it on this phone. */
class SessionImpl(private val api: LekkerApi, private val store: SessionStore) : Session {
    private val _state = MutableStateFlow(stored())
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    override val owner: Owner?
        get() = (state.value as? SessionState.SignedIn)?.let { Owner(store.server.orEmpty(), it.me.id, it.household.id) }

    override val server: String? get() = store.server

    init {
        api.onSessionEnded = ::forget
    }

    override suspend fun connect(address: String) {
        val parsed = parseServerAddress(address) ?: throw ApiException("Enter an address like lekker.example.com")
        val found = api.findServer(parsed)
        // A sign-in is only ever for the server it was made on.
        if (found != store.server) store.signOut()
        store.server = found
        _state.value = stored()
    }

    override fun changeServer() {
        store.signOut()
        store.server = null
        _state.value = stored()
    }

    override suspend fun signIn(email: String, password: String): Unit =
        start { api.startSession("/api/auth/login", LoginRequest(email, password)) }

    override suspend fun register(name: String, email: String, password: String, inviteCode: String): Unit =
        start { api.startSession("/api/auth/register", RegisterRequest(email, password, name, inviteCode.ifBlank { null })) }

    override suspend fun createHousehold(name: String): Unit = update(api.post("/api/households", CreateHouseholdRequest(name)))

    override suspend fun joinHousehold(code: String): Unit = update(api.post("/api/households/join", JoinHouseholdRequest(code)))

    override suspend fun switchHousehold(id: Long): Unit = update(api.put("/api/households/current", SwitchHouseholdRequest(id)))

    override suspend fun refresh() {
        val token = store.token ?: return
        val me = try {
            api.get<MeResponse>("/api/me")
        } catch (_: ApiException) {
            return
        }
        if (store.token == token) update(me)
    }

    override suspend fun changePassword(current: String, new: String) {
        val me = store.me ?: return
        start { api.newSession("/api/auth/password", ChangePasswordRequest(current, new)).first to me }
    }

    override suspend fun signOut() {
        try {
            api.post<Unit, Map<String, String>>("/api/auth/logout", emptyMap())
        } catch (_: ApiException) {
            // The session on the server runs out by itself.
        } finally {
            forget()
        }
    }

    private suspend fun start(signIn: suspend () -> Pair<String, MeResponse>) {
        val server = store.server
        val (token, me) = signIn()
        // They chose another server while this one was answering, which mustn't be sent this one's session.
        if (store.server != server) return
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
