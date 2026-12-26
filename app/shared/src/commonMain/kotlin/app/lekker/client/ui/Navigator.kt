package app.lekker.client.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavController

/** Goes to the app's pages. Close any open sheet first: it belongs to the page you're leaving. */
class Navigator(private val nav: NavController) {
    fun open(route: Any) = nav.navigate(route) { launchSingleTop = true }

    /** Goes from a page to another of the same kind, like a recipe to one it uses. Back returns to the first. */
    fun openAnother(route: Any) = nav.navigate(route)

    /** Goes to a page in place of the open one, so Back doesn't return to it. */
    fun replace(route: Any) {
        val open = nav.currentDestination?.id
        nav.navigate(route) { if (open != null) popUpTo(open) { inclusive = true } }
    }

    fun back() {
        nav.popBackStack()
    }

    /** Leaves a page that's been turned off, for the one before it, or [home] when it's the first. */
    internal fun leaveHidden(home: Tab) {
        if (nav.previousBackStackEntry != null) back() else replace(home.route)
    }

    private fun isOpen(tab: Tab) = runCatching { nav.getBackStackEntry(tab.route) }.isSuccess

    /** Opens a tab where it was left. Doing it again goes back to the tab's first page. [start] is the first the app opened with, which may be hidden since. */
    internal fun openTab(tab: Tab, current: Tab, start: Tab, home: Tab) {
        if (tab == current && nav.popBackStack(tab.route, inclusive = false)) return
        nav.navigate(tab.route) {
            // Back always returns to the first tab, and each tab remembers where it was.
            popUpTo(if (isOpen(start)) start.route else home.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Only pages inside the tabs can open others") }
