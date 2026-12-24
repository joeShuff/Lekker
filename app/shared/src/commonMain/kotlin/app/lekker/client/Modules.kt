package app.lekker.client

import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.PreferencesImpl
import app.lekker.client.data.SessionImpl
import app.lekker.client.data.SessionStore
import app.lekker.client.data.SyncImpl
import app.lekker.client.domain.AppScope
import app.lekker.client.domain.Preferences
import app.lekker.client.domain.Session
import app.lekker.client.domain.Sync
import app.lekker.client.shopping.data.ShoppingRepositoryImpl
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.shopping.ui.ShoppingViewModel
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
import org.koin.dsl.bind
import org.koin.dsl.module

// Functions, because a module holds on to what it made: tests each start with their own.

/** What talks to the server and remembers things. One of each for the whole app. */
internal fun dataModule() = module {
    singleOf(::SessionStore)
    singleOf(::LekkerApi)
    singleOf(::SessionImpl) bind Session::class
    singleOf(::LiveUpdates)
    singleOf(::SyncImpl) bind Sync::class
    singleOf(::PreferencesImpl) bind Preferences::class
    singleOf(::AppScope)
    singleOf(::ShoppingRepositoryImpl) bind ShoppingRepository::class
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
