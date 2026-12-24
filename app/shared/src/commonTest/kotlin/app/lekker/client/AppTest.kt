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
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import org.koin.compose.KoinIsolatedContext
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Like performClick, which on desktop calls the click handler off the main thread, where navigation refuses to run. */
private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick)

@OptIn(ExperimentalTestApi::class)
class AppTest {
    @Test
    fun fromFirstLaunchToTheTabsAndOutAgain() = runComposeUiTest {
        val server = FakeServer()
        setContent { KoinIsolatedContext(server.app) { App() } }

        onNode(hasText("Server address") and hasSetTextAction()).performTextInput("lekker.test")
        onNodeWithText("Connect").tap()

        waitUntilExactlyOneExists(hasText("Signing in to lekker.test"))
        onNode(hasText("Email") and hasSetTextAction()).performTextInput("joe@example.com")
        onNode(hasText("Password") and hasSetTextAction()).performTextInput("password123")
        onNodeWithText("Sign in").tap()

        val plan = hasText("Plan") and isSelectable()
        waitUntilExactlyOneExists(plan)
        onNode(plan).assertIsSelected()

        onNode(hasText("You") and isSelectable()).tap()
        waitUntilExactlyOneExists(hasText("joe@example.com"))
        onNodeWithText("Sign out").tap()
        waitUntilExactlyOneExists(hasText("Signing in to lekker.test"))
    }

    @Test
    fun shopping() = runComposeUiTest {
        val server = FakeServer()
        server.items = listOf(shoppingItem(1, "Milk"), shoppingItem(2, "Eggs"))
        setContent { KoinIsolatedContext(server.app) { App() } }
        runOnIdle {
            CoroutineScope(Dispatchers.Main).launch {
                server.session.connect("lekker.test")
                server.session.signIn("joe@example.com", "password123")
            }
        }
        val tab = hasText("Shopping") and isSelectable()
        waitUntilExactlyOneExists(tab)
        onNode(tab).tap()
        waitUntilExactlyOneExists(hasText("Milk"))

        onNodeWithText("Milk").tap()
        waitUntil { server.bought.map { it.name } == listOf("Milk") }

        onNode(hasText("Add an item") and hasSetTextAction()).performTextInput("ban")
        waitUntilExactlyOneExists(hasText("Bananas"))
        onNodeWithText("Bananas").tap()
        waitUntil { server.items.map { it.name } == listOf("Eggs", "Bananas") }

        onNodeWithText("Eggs").performSemanticsAction(SemanticsActions.OnLongClick)
        waitUntilExactlyOneExists(hasText("Item") and hasSetTextAction())
        onNode(hasText("Item") and hasSetTextAction()).performTextReplacement("Duck eggs")
        onNodeWithText("Save").tap()
        waitUntil { server.items.first().name == "Duck eggs" }
        waitUntilExactlyOneExists(hasText("Duck eggs"))
    }
}
