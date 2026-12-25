package app.lekker.client.data

import app.lekker.client.FakeServer
import app.lekker.client.domain.SessionState
import app.lekker.client.home
import app.lekker.client.joe
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

class SessionTest {
    private val settings = MapSettings()
    private val server = FakeServer(settings)
    private val session = server.session

    private suspend fun signIn() {
        session.connect("lekker.test")
        session.signIn("joe@example.com", "password123")
    }

    @Test
    fun signsInAndStaysSignedInNextTime() = runTest {
        assertEquals(SessionState.NeedsServer, session.state.value)
        session.connect("lekker.test")
        assertEquals(SessionState.SignedOut("https://lekker.test"), session.state.value)
        session.signIn("joe@example.com", "password123")
        assertEquals(SessionState.SignedIn(joe, home), session.state.value)

        val offline = FakeServer(settings).apply { online = false }
        offline.session.refresh()
        assertEquals(SessionState.SignedIn(joe, home), offline.session.state.value)
    }

    @Test
    fun refusesWebsitesThatAreNotLekker() = runTest {
        val e = assertFailsWith<ApiException> { session.connect("blog.test") }
        assertEquals("There's no Lekker server at https://blog.test", e.message)
        assertEquals(SessionState.NeedsServer, session.state.value)
    }

    @Test
    fun saysSoWhenTheServerCannotBeReached() = runTest {
        server.online = false
        val e = assertFailsWith<ApiException> { session.connect("lekker.test") }
        assertEquals("Can't reach https://lekker.test. Check the address and your connection.", e.message)
    }

    @Test
    fun anExpiredSessionSignsOutButKeepsTheServer() = runTest {
        signIn()
        server.token = "another"
        session.refresh()
        assertEquals(SessionState.SignedOut("https://lekker.test"), session.state.value)
    }

    @Test
    fun leavingTheHouseholdAsksForANewOne() = runTest {
        signIn()
        server.me = joe.copy(currentHouseholdId = null, households = emptyList())
        session.refresh()
        assertIs<SessionState.NeedsHousehold>(session.state.value)
    }

    @Test
    fun signsOutEvenWhenOffline() = runTest {
        signIn()
        server.online = false
        session.signOut()
        assertEquals(SessionState.SignedOut("https://lekker.test"), session.state.value)
    }

    @Test
    fun aNewPasswordKeepsThisPhoneSignedIn() = runTest {
        signIn()
        session.changePassword("password123", "password456")
        assertEquals("""{"currentPassword":"password123","newPassword":"password456"}""", server.bodies["POST /api/auth/password"])
        session.refresh() // The old session no longer works.
        assertEquals(SessionState.SignedIn(joe, home), session.state.value)
    }

    @Test
    fun aWrongPasswordChangesNothing() = runTest {
        signIn()
        val e = assertFailsWith<ApiException> { session.changePassword("password", "password456") }
        assertEquals("That's not your current password", e.message)
        session.refresh()
        assertEquals(SessionState.SignedIn(joe, home), session.state.value)
    }

    @Test
    fun keepsAnHttpsOnlySessionOffPlainHttp() = runTest {
        session.connect("http://lekker.test")
        assertFailsWith<ApiException> { session.signIn("joe@example.com", "password123") }
        assertEquals(SessionState.SignedOut("http://lekker.test"), session.state.value)
    }

    @Test
    fun movingToAnotherServerLeavesTheSignInBehind() = runTest {
        signIn()
        session.connect("http://lekker.test")
        assertEquals(SessionState.SignedOut("http://lekker.test"), session.state.value)
    }
}
