package app.lekker.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.lekker.client.account.ui.ApiKeysScreen
import app.lekker.client.account.ui.HouseholdScreen
import app.lekker.client.account.ui.YouScreen
import app.lekker.client.domain.SessionState
import app.lekker.client.domain.label
import app.lekker.client.imports.ui.ImportFormScreen
import app.lekker.client.imports.ui.ImportRunScreen
import app.lekker.client.imports.ui.ImportScreen
import app.lekker.client.manage.ui.AislesScreen
import app.lekker.client.manage.ui.IngredientsScreen
import app.lekker.client.manage.ui.ListsAndShopsScreen
import app.lekker.client.offline.ui.SyncStatus
import app.lekker.client.plan.ui.PlanScreen
import app.lekker.client.recipes.domain.haveOf
import app.lekker.client.recipes.ui.FindRecipesScreen
import app.lekker.client.recipes.ui.IngredientRecipesScreen
import app.lekker.client.recipes.ui.RecipeEditScreen
import app.lekker.client.recipes.ui.RecipeScreen
import app.lekker.client.recipes.ui.RecipesScreen
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_plan
import app.lekker.client.resources.ic_recipes
import app.lekker.client.resources.ic_shopping
import app.lekker.client.resources.ic_you
import app.lekker.client.shopping.ui.ShoppingScreen
import app.lekker.client.stock.ui.StockScreen
import app.lekker.client.timers.ui.TimerBar
import app.lekker.client.ui.theme.link
import app.lekker.household.HouseholdFeatures
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.koinInject

@Serializable data object PlanRoute
@Serializable data object RecipesRoute
@Serializable data class FindRecipesRoute(/** What they have, to start with. */ val haves: List<String> = emptyList())
@Serializable data class RecipeRoute(val id: Long, /** Goes to this step, from 1. */ val step: Int = 0, /** To start with, or 0 for its own. */ val servings: Int = 0)
/** Without an id, it's a new one. */
@Serializable data class RecipeEditRoute(val id: Long = 0)
@Serializable data object ShoppingRoute
@Serializable data object FreezerRoute
@Serializable data object YouRoute
@Serializable data object ListsAndShopsRoute
@Serializable data object HouseholdRoute
@Serializable data object ApiKeysRoute
@Serializable data object ImportRoute
@Serializable data class ImportFormRoute(val provider: String, val action: String, /** To start with. */ val link: String = "")
@Serializable data class ImportRunRoute(val id: Long)
@Serializable data object AislesRoute
@Serializable data object IngredientsRoute
@Serializable data class IngredientRecipesRoute(val id: Long)

/** The tabs along the bottom, in order. The same ones as the web app. */
internal enum class Tab(val route: Any, val label: String, val icon: DrawableResource) {
    Plan(PlanRoute, "Plan", Res.drawable.ic_plan),
    Recipes(RecipesRoute, "Recipes", Res.drawable.ic_recipes),
    Shopping(ShoppingRoute, "Shopping", Res.drawable.ic_shopping),
    Freezer(FreezerRoute, "Freezer", Res.drawable.ic_freezer),
    You(YouRoute, "You", Res.drawable.ic_you),
}

/** The tabs of what the household uses. Recipes are always there. */
private fun HouseholdFeatures.tabs() = Tab.entries.filter {
    when (it) {
        Tab.Plan -> plan
        Tab.Shopping -> shopping
        Tab.Freezer -> freezer
        Tab.Recipes, Tab.You -> true
    }
}

/** Whether this page belongs to something the household has turned off. */
private fun NavDestination.isHidden(features: HouseholdFeatures) =
    !features.plan && hasRoute<PlanRoute>() ||
        !features.freezer && hasRoute<FreezerRoute>() ||
        !features.shopping && (hasRoute<ShoppingRoute>() || hasRoute<ListsAndShopsRoute>() || hasRoute<AislesRoute>())

/** The app once signed in: the pages, with the tabs under them. */
@Composable
fun MainScreen(session: SessionState.SignedIn, pages: PageOpener = koinInject()) {
    val nav = rememberNavController()
    val navigator = remember(nav) { Navigator(nav) }
    val entry by nav.currentBackStackEntryAsState()
    val features = session.household.features
    val tabs = features.tabs()
    // Stays the same while the app is open, as changing it would close every page.
    val start = rememberSaveable { tabs.first() }
    // A recipe can be opened from more than one tab, so the last tab's own page decides which one we're in.
    var current by rememberSaveable { mutableStateOf(start) }
    LaunchedEffect(entry) {
        Tab.entries.find { entry?.destination?.hasRoute(it.route::class) == true }?.let { current = it }
    }
    // Someone in the household may turn off what's on screen, or what Back leads to.
    LaunchedEffect(entry, features) {
        if (entry?.destination?.isHidden(features) == true) navigator.leaveHidden(tabs.first())
    }

    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    CompositionLocalProvider(LocalHousehold provides session.household, LocalNavigator provides navigator) {
        Column(Modifier.fillMaxSize().imePadding()) {
            NavHost(
                nav,
                startDestination = start.route,
                modifier = Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars),
            ) {
                composable<PlanRoute> { PlanScreen() }
                composable<RecipesRoute> { RecipesScreen() }
                composable<FindRecipesRoute> { FindRecipesScreen(it.toRoute<FindRecipesRoute>().haves.map(::haveOf)) }
                composable<RecipeRoute> { it.toRoute<RecipeRoute>().let { route -> key(route.id) { RecipeScreen(route.id, route.step, route.servings) } } }
                composable<RecipeEditRoute> { RecipeEditScreen(it.toRoute<RecipeEditRoute>().id) }
                composable<ShoppingRoute> { ShoppingScreen(session.household.unitSystem) }
                composable<FreezerRoute> { StockScreen() }
                composable<YouRoute> { YouScreen(session) }
                composable<ListsAndShopsRoute> { ListsAndShopsScreen() }
                composable<HouseholdRoute> { HouseholdScreen(session.me) }
                composable<ApiKeysRoute> { ApiKeysScreen() }
                composable<ImportRoute> { ImportScreen() }
                composable<ImportFormRoute> { it.toRoute<ImportFormRoute>().let { route -> ImportFormScreen(route.provider, route.action, route.link) } }
                composable<ImportRunRoute> { ImportRunScreen(it.toRoute<ImportRunRoute>().id) }
                composable<AislesRoute> { AislesScreen() }
                composable<IngredientsRoute> { IngredientsScreen() }
                composable<IngredientRecipesRoute> { IngredientRecipesScreen(it.toRoute<IngredientRecipesRoute>().id) }
            }
            // Typing needs the room more.
            if (!typing) {
                SyncStatus()
                TimerBar()
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == current,
                            onClick = { navigator.openTab(tab, current, start, home = tabs.first()) },
                            icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.link),
                        )
                    }
                }
            }
        }
        val opening by pages.waiting.collectAsStateWithLifecycle()
        LaunchedEffect(opening) {
            opening?.let {
                navigator.open(it)
                pages.opened()
            }
        }
    }
}
