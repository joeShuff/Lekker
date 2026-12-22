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
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.lekker.client.LocalHousehold
import app.lekker.client.LocalLekker
import app.lekker.client.account.ApiKeysScreen
import app.lekker.client.account.HouseholdScreen
import app.lekker.client.account.YouScreen
import app.lekker.client.data.Cache
import app.lekker.client.data.LocalCache
import app.lekker.client.data.SessionState
import app.lekker.client.imports.ImportFormScreen
import app.lekker.client.imports.ImportRunScreen
import app.lekker.client.imports.ImportScreen
import app.lekker.client.manage.AislesScreen
import app.lekker.client.manage.IngredientsScreen
import app.lekker.client.manage.ListsAndShopsScreen
import app.lekker.client.offline.SyncStatus
import app.lekker.client.plan.PlanScreen
import app.lekker.client.recipes.RecipeEditScreen
import app.lekker.client.recipes.RecipeScreen
import app.lekker.client.recipes.RecipesScreen
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_freezer
import app.lekker.client.resources.ic_plan
import app.lekker.client.resources.ic_recipes
import app.lekker.client.resources.ic_shopping
import app.lekker.client.resources.ic_you
import app.lekker.client.shopping.ShoppingScreen
import app.lekker.client.shopping.ShoppingStore
import app.lekker.client.stock.StockScreen
import app.lekker.client.timers.TimerBar
import app.lekker.client.ui.theme.link
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Serializable data object PlanRoute
@Serializable data object RecipesRoute
@Serializable data class RecipeRoute(val id: Long, /** Goes to this step, from 1. */ val step: Int = 0)
/** Without an id, it's a new one. */
@Serializable data class RecipeEditRoute(val id: Long = 0)
@Serializable data object ShoppingRoute
@Serializable data object FreezerRoute
@Serializable data object YouRoute
@Serializable data object ListsAndShopsRoute
@Serializable data object HouseholdRoute
@Serializable data object ApiKeysRoute
@Serializable data object ImportRoute
@Serializable data class ImportFormRoute(val provider: String, val action: String)
@Serializable data class ImportRunRoute(val id: Long)
@Serializable data object AislesRoute
@Serializable data object IngredientsRoute

/** The tabs along the bottom, in order. The same ones as the web app. */
internal enum class Tab(val route: Any, val label: String, val icon: DrawableResource) {
    Plan(PlanRoute, "Plan", Res.drawable.ic_plan),
    Recipes(RecipesRoute, "Recipes", Res.drawable.ic_recipes),
    Shopping(ShoppingRoute, "Shopping", Res.drawable.ic_shopping),
    Freezer(FreezerRoute, "Freezer", Res.drawable.ic_freezer),
    You(YouRoute, "You", Res.drawable.ic_you),
}

/** The app once signed in: the pages, with the tabs under them. */
@Composable
fun MainScreen(session: SessionState.SignedIn) {
    val lekker = LocalLekker.current
    val cache = remember(session.household.id) { Cache(lekker) }
    val shopping = remember(cache) { ShoppingStore(lekker, cache) }
    val nav = rememberNavController()
    val navigator = remember(nav) { Navigator(nav) }
    val entry by nav.currentBackStackEntryAsState()
    // A recipe can be opened from more than one tab, so the last tab's own page decides which one we're in.
    var current by rememberSaveable { mutableStateOf(Tab.Plan) }
    LaunchedEffect(entry) {
        Tab.entries.find { entry?.destination?.hasRoute(it.route::class) == true }?.let { current = it }
    }

    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    CompositionLocalProvider(LocalCache provides cache, LocalHousehold provides session.household, LocalNavigator provides navigator) {
        Column(Modifier.fillMaxSize().imePadding()) {
            NavHost(
                nav,
                startDestination = PlanRoute,
                modifier = Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars),
            ) {
                composable<PlanRoute> { PlanScreen() }
                composable<RecipesRoute> { RecipesScreen() }
                composable<RecipeRoute> { it.toRoute<RecipeRoute>().let { route -> key(route.id) { RecipeScreen(route.id, route.step) } } }
                composable<RecipeEditRoute> { RecipeEditScreen(it.toRoute<RecipeEditRoute>().id.takeIf { id -> id > 0 }) }
                composable<ShoppingRoute> { ShoppingScreen(shopping, session.household.unitSystem) }
                composable<FreezerRoute> { StockScreen() }
                composable<YouRoute> { YouScreen(session) }
                composable<ListsAndShopsRoute> { ListsAndShopsScreen() }
                composable<HouseholdRoute> { HouseholdScreen(session.me) }
                composable<ApiKeysRoute> { ApiKeysScreen() }
                composable<ImportRoute> { ImportScreen() }
                composable<ImportFormRoute> { it.toRoute<ImportFormRoute>().let { route -> ImportFormScreen(route.provider, route.action) } }
                composable<ImportRunRoute> { ImportRunScreen(it.toRoute<ImportRunRoute>().id) }
                composable<AislesRoute> { AislesScreen() }
                composable<IngredientsRoute> { IngredientsScreen() }
            }
            // Typing needs the room more.
            if (!typing) {
                SyncStatus()
                TimerBar()
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == current,
                            onClick = { navigator.openTab(tab, current) },
                            icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.link),
                        )
                    }
                }
            }
        }
        val opening by lekker.opening.collectAsStateWithLifecycle()
        LaunchedEffect(opening) {
            opening?.let {
                navigator.open(it)
                lekker.opened()
            }
        }
    }
}
