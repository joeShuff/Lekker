package app.lekker.client

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import kotlin.test.Test
import org.koin.compose.KoinIsolatedContext

/** Like performClick, which on desktop calls the click handler off the main thread, where navigation refuses to run. */
private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick)

/** In milliseconds. The first screen takes a few seconds to load on a busy machine, and Compose only waits for one. */
private const val PATIENCE = 20_000L

@OptIn(ExperimentalTestApi::class)
class AppTest {
    @Test
    fun fromFirstLaunchToTheTabsAndOutAgain() = runComposeUiTest {
        val server = FakeServer()
        setContent { KoinIsolatedContext(server.app) { App() } }

        onNode(hasText("Server address") and hasSetTextAction()).performTextInput("lekker.test")
        onNodeWithText("Connect").tap()

        waitUntilExactlyOneExists(hasText("Signing in to lekker.test"), PATIENCE)
        onNode(hasText("Email") and hasSetTextAction()).performTextInput("joe@example.com")
        onNode(hasText("Password") and hasSetTextAction()).performTextInput("password123")
        onNodeWithText("Sign in").tap()

        val plan = hasText("Plan") and isSelectable()
        waitUntilExactlyOneExists(plan, PATIENCE)
        onNode(plan).assertIsSelected()

        onNode(hasText("You") and isSelectable()).tap()
        waitUntilExactlyOneExists(hasText("joe@example.com"), PATIENCE)
        onNodeWithText("Sign out").tap()
        waitUntilExactlyOneExists(hasText("Signing in to lekker.test"), PATIENCE)
    }
}
