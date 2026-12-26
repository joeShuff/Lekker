package app.lekker.client

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import app.lekker.client.domain.today
import app.lekker.client.ui.PageOpener
import app.lekker.household.HouseholdFeatures
import app.lekker.imports.ImportActionDto
import app.lekker.imports.ImportField
import app.lekker.imports.ImportProviderDto
import app.lekker.plan.MealDto
import app.lekker.recipes.MadeFrom
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeIngredientDto
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        setContent { OnScreen { KoinIsolatedContext(server.app) { App() } } }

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

    @Test
    fun shopping() = runComposeUiTest {
        val server = FakeServer()
        server.items = listOf(shoppingItem(1, "Milk"), shoppingItem(2, "Eggs"))
        setContent { OnScreen { KoinIsolatedContext(server.app) { App() } } }
        runOnIdle {
            CoroutineScope(Dispatchers.Main).launch {
                server.session.connect("lekker.test")
                server.session.signIn("joe@example.com", "password123")
            }
        }
        val tab = hasText("Shopping") and isSelectable()
        waitUntilExactlyOneExists(tab, PATIENCE)
        onNode(tab).tap()
        waitUntilExactlyOneExists(hasText("Milk"), PATIENCE)

        onNodeWithText("Milk").tap()
        waitUntil(timeoutMillis = PATIENCE) { server.bought.map { it.name } == listOf("Milk") }

        onNode(hasText("Add an item") and hasSetTextAction()).performTextInput("ban")
        waitUntilExactlyOneExists(hasText("Bananas"), PATIENCE)
        onNodeWithText("Bananas").tap()
        waitUntil(timeoutMillis = PATIENCE) { server.items.map { it.name } == listOf("Eggs", "Bananas") }

        onNodeWithText("Eggs").performSemanticsAction(SemanticsActions.OnLongClick)
        waitUntilExactlyOneExists(hasText("Item") and hasSetTextAction(), PATIENCE)
        onNode(hasText("Item") and hasSetTextAction()).performTextReplacement("Duck eggs")
        onNodeWithText("Save").tap()
        waitUntil(timeoutMillis = PATIENCE) { server.items.first().name == "Duck eggs" }
        waitUntilExactlyOneExists(hasText("Duck eggs"), PATIENCE)
    }

    @Test
    fun opensALinkSharedFromTheBrowser() = runComposeUiTest {
        val server = FakeServer()
        val action = ImportActionDto("link", "From a link", "", listOf(ImportField.Text("url", "Recipe link")))
        server.answer("GET /api/import/providers", listOf(ImportProviderDto("website", "Website", "", "link", listOf(action))))
        // It waits until someone has signed in.
        val pages = server.app.koin.get<PageOpener>()
        pages.importShared("Leek pie https://recipes.test/pie")
        setContent { OnScreen { KoinIsolatedContext(server.app) { App() } } }
        runOnIdle {
            CoroutineScope(Dispatchers.Main).launch {
                server.session.connect("lekker.test")
                server.session.signIn("joe@example.com", "password123")
            }
        }
        waitUntilExactlyOneExists(hasText("https://recipes.test/pie") and hasSetTextAction(), PATIENCE)
        // Another one while that's still open.
        runOnIdle { pages.importShared("https://recipes.test/soup") }
        waitUntilExactlyOneExists(hasText("https://recipes.test/soup") and hasSetTextAction(), PATIENCE)
    }

    @Test
    fun hidesWhatTheHouseholdHasTurnedOff() = runComposeUiTest {
        val server = FakeServer()
        fun use(features: HouseholdFeatures) {
            server.me = joe.copy(households = listOf(home.copy(features = features)))
        }
        fun tab(name: String) = hasText(name) and isSelectable()
        use(HouseholdFeatures(plan = false))
        setContent { OnScreen { KoinIsolatedContext(server.app) { App() } } }
        val scope = CoroutineScope(Dispatchers.Main)
        runOnIdle {
            scope.launch {
                server.session.connect("lekker.test")
                server.session.signIn("joe@example.com", "password123")
            }
        }
        waitUntilExactlyOneExists(tab("Recipes"), PATIENCE)
        onNode(tab("Recipes")).assertIsSelected()
        onNode(tab("Plan")).assertDoesNotExist()

        // Someone turns off the page we're on, and the plan back on.
        onNode(tab("Freezer")).tap()
        waitUntil(timeoutMillis = PATIENCE) { onNode(tab("Freezer")).fetchSemanticsNode().config[SemanticsProperties.Selected] }
        use(HouseholdFeatures(freezer = false))
        runOnIdle { scope.launch { server.session.refresh() } }
        waitUntilDoesNotExist(tab("Freezer"), PATIENCE)
        waitUntil(timeoutMillis = PATIENCE) { onNode(tab("Recipes")).fetchSemanticsNode().config[SemanticsProperties.Selected] }
        onNode(tab("Plan")).tap()
        waitUntil(timeoutMillis = PATIENCE) { onNode(tab("Plan")).fetchSemanticsNode().config[SemanticsProperties.Selected] }

        // The app opened with recipes, so with the plan off again that's where it goes.
        use(HouseholdFeatures(plan = false))
        runOnIdle { scope.launch { server.session.refresh() } }
        waitUntilDoesNotExist(tab("Plan"), PATIENCE)
        waitUntil(timeoutMillis = PATIENCE) { onNode(tab("Recipes")).fetchSemanticsNode().config[SemanticsProperties.Selected] }
    }

    @Test
    fun goesFromARecipeToOneItUsesAndBack() = runComposeUiTest {
        val server = FakeServer()
        val roux = RecipeIngredientDto(1, 8, "Roux block", madeFrom = MadeFrom(2, "Curry roux", 2.0))
        server.answer("GET /api/recipes/1", RecipeDetail(1, "Katsu", servings = 4, ingredients = listOf(roux), createdAt = "", updatedAt = ""))
        server.answer("GET /api/recipes/2", RecipeDetail(2, "Curry roux", servings = 8, createdAt = "", updatedAt = ""))
        server.app.koin.get<PageOpener>().openRecipe(1, 0)
        setContent { OnScreen { KoinIsolatedContext(server.app) { App() } } }
        runOnIdle {
            CoroutineScope(Dispatchers.Main).launch {
                server.session.connect("lekker.test")
                server.session.signIn("joe@example.com", "password123")
            }
        }
        val link = hasText("Make your own: Curry roux")
        waitUntilExactlyOneExists(link, PATIENCE)
        onNode(link).tap()
        // Opened for as much as the first one needs.
        waitUntilExactlyOneExists(hasContentDescription("Serves 2"), PATIENCE)
        onNode(hasContentDescription("Back")).tap()
        waitUntilExactlyOneExists(link, PATIENCE)
    }

    @Test
    fun opensAPlannedRecipeForTheServingsPlanned() = runComposeUiTest {
        val server = FakeServer()
        val meal = MealDto(1, today().toString(), "dinner", "Katsu", recipeId = 1, servings = 6)
        server.answer("GET /api/meal-plan", listOf(meal))
        server.answer("GET /api/recipes/1", RecipeDetail(1, "Katsu", servings = 2, createdAt = "", updatedAt = ""))
        setContent { OnScreen { KoinIsolatedContext(server.app) { App() } } }
        runOnIdle {
            CoroutineScope(Dispatchers.Main).launch {
                server.session.connect("lekker.test")
                server.session.signIn("joe@example.com", "password123")
            }
        }
        waitUntilExactlyOneExists(hasText("Katsu") and hasClickAction(), PATIENCE)
        onNode(hasText("Katsu") and hasClickAction()).tap()
        waitUntilExactlyOneExists(hasText("Open recipe"), PATIENCE)
        onNodeWithText("Open recipe").tap()
        waitUntilExactlyOneExists(hasContentDescription("Serves 6"), PATIENCE)
    }
}
