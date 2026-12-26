package app.lekker.client.ui.screens

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import app.lekker.client.FakeServer
import app.lekker.client.domain.SessionState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private val server = FakeServer()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun signsIn() = runTest {
        server.session.connect("lekker.test")
        val viewModel = AuthViewModel(server.session, SavedStateHandle())
        assertFalse(viewModel.ready)
        viewModel.email.setTextAndPlaceCursorAtEnd("joe@example.com")
        viewModel.password.setTextAndPlaceCursorAtEnd("password123")
        assertTrue(viewModel.ready)
        viewModel.submit()
        server.session.state.first { it is SessionState.SignedIn }
    }

    @Test
    fun switchingFormClearsTheError() {
        val viewModel = AuthViewModel(server.session, SavedStateHandle())
        viewModel.submit() // There's no server yet.
        assertEquals("Choose a Lekker server first", viewModel.submitting.error)
        viewModel.switchForm()
        assertTrue(viewModel.registering)
        assertNull(viewModel.submitting.error)
    }
}
