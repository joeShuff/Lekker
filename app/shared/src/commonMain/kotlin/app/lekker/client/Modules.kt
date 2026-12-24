package app.lekker.client

import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Preferences
import app.lekker.client.data.Session
import app.lekker.client.data.SessionStore
import app.lekker.client.shopping.ShoppingRepository
import app.lekker.client.shopping.ShoppingViewModel
import app.lekker.client.ui.screens.AuthViewModel
import app.lekker.client.ui.screens.ComingSoonViewModel
import app.lekker.client.ui.screens.HouseholdSetupViewModel
import app.lekker.client.ui.screens.ServerViewModel
import app.lekker.client.ui.screens.YouViewModel
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

// Functions, because a module holds on to what it made: tests each start with their own.

/** What talks to the server and remembers things. One of each for the whole app. */
internal fun dataModule() = module {
    singleOf(::SessionStore)
    singleOf(::LekkerApi)
    singleOf(::Session)
    singleOf(::LiveUpdates)
    singleOf(::Preferences)
    singleOf(::AppScope)
    singleOf(::ShoppingRepository)
}

/** One for each screen, made when it opens. */
internal fun viewModelModule() = module {
    viewModelOf(::AppViewModel)
    viewModelOf(::ServerViewModel)
    viewModelOf(::AuthViewModel)
    viewModelOf(::HouseholdSetupViewModel)
    viewModelOf(::ComingSoonViewModel)
    viewModelOf(::YouViewModel)
    viewModelOf(::ShoppingViewModel)
}

/**
 * Sets up dependency injection. Each platform calls this once, before showing [App].
 * Its [platform] module has what only it can make: `Settings` that are safe for the sign-in, and an `HttpClientEngine`.
 */
fun startLekker(platform: Module): KoinApplication = startKoin { modules(platform, dataModule(), viewModelModule()) }
