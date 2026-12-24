package app.lekker.client

import app.lekker.client.account.ApiKeyRepository
import app.lekker.client.account.ApiKeysViewModel
import app.lekker.client.account.HouseholdFormsViewModel
import app.lekker.client.account.HouseholdRepository
import app.lekker.client.account.HouseholdViewModel
import app.lekker.client.account.ServerRepository
import app.lekker.client.account.YouViewModel
import app.lekker.client.data.Cache
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.Photos
import app.lekker.client.data.Preferences
import app.lekker.client.data.Session
import app.lekker.client.data.SessionStore
import app.lekker.client.imports.ImportFormViewModel
import app.lekker.client.imports.ImportRepository
import app.lekker.client.imports.ImportRunViewModel
import app.lekker.client.imports.ImportViewModel
import app.lekker.client.ingredients.AisleRepository
import app.lekker.client.ingredients.IngredientRepository
import app.lekker.client.manage.AisleViewModel
import app.lekker.client.manage.AislesViewModel
import app.lekker.client.manage.IngredientViewModel
import app.lekker.client.manage.IngredientsViewModel
import app.lekker.client.manage.ListViewModel
import app.lekker.client.manage.ListsAndShopsViewModel
import app.lekker.client.manage.ShopViewModel
import app.lekker.client.offline.Outbox
import app.lekker.client.offline.SyncViewModel
import app.lekker.client.plan.AddMealViewModel
import app.lekker.client.plan.MealFeedbackViewModel
import app.lekker.client.plan.MealViewModel
import app.lekker.client.plan.PlanRepository
import app.lekker.client.plan.PlanShoppingViewModel
import app.lekker.client.plan.PlanViewModel
import app.lekker.client.recipes.RecipeEditViewModel
import app.lekker.client.recipes.RecipeOpener
import app.lekker.client.recipes.RecipeRepository
import app.lekker.client.recipes.RecipeSearchViewModel
import app.lekker.client.recipes.RecipeViewModel
import app.lekker.client.recipes.RecipesViewModel
import app.lekker.client.recipes.ShareRecipeViewModel
import app.lekker.client.shopping.AddToListViewModel
import app.lekker.client.shopping.ShoppingRepository
import app.lekker.client.shopping.ShoppingViewModel
import app.lekker.client.stock.AddStockViewModel
import app.lekker.client.stock.Cooked
import app.lekker.client.stock.EditStockViewModel
import app.lekker.client.stock.StockHistoryViewModel
import app.lekker.client.stock.StockRepository
import app.lekker.client.stock.StockViewModel
import app.lekker.client.timers.Timers
import app.lekker.client.timers.TimersViewModel
import app.lekker.client.ui.screens.AuthViewModel
import app.lekker.client.ui.screens.HouseholdSetupViewModel
import app.lekker.client.ui.screens.ServerViewModel
import app.lekker.client.ui.theme.ThemeSetting
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingListSummary
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

// Functions, because a module holds on to what it made: tests each start with their own.

/** What talks to the server and remembers things. One of each for the whole app. */
internal fun dataModule() = module {
    singleOf(::SessionStore)
    singleOf(::LekkerApi)
    singleOf(::Session)
    singleOf(::LiveUpdates)
    singleOf(::Preferences)
    singleOf(::AppScope)
    singleOf(::Cache)
    singleOf(::Photos)
    singleOf(::ShoppingRepository)
    singleOf(::StockRepository)
    singleOf(::RecipeRepository)
    singleOf(::PlanRepository)
    singleOf(::IngredientRepository)
    single { Timers(get(), get()) }
    singleOf(::RecipeOpener)
    singleOf(::AisleRepository)
    singleOf(::ThemeSetting)
    singleOf(::HouseholdRepository)
    singleOf(::ApiKeyRepository)
    singleOf(::ImportRepository)
    singleOf(::Outbox)
    singleOf(::ServerRepository)
}

/** One for each screen, made when it opens. */
internal fun viewModelModule() = module {
    viewModelOf(::AppViewModel)
    viewModelOf(::ServerViewModel)
    viewModelOf(::AuthViewModel)
    viewModelOf(::HouseholdSetupViewModel)
    viewModelOf(::YouViewModel)
    viewModelOf(::ShoppingViewModel)
    viewModelOf(::StockViewModel)
    viewModelOf(::StockHistoryViewModel)
    viewModel { (cooked: Cooked?) -> AddStockViewModel(cooked, get()) }
    viewModelOf(::EditStockViewModel)
    viewModelOf(::RecipeSearchViewModel)
    viewModelOf(::PlanViewModel)
    viewModelOf(::AddMealViewModel)
    viewModelOf(::MealViewModel)
    viewModelOf(::MealFeedbackViewModel)
    viewModelOf(::PlanShoppingViewModel)
    viewModelOf(::AddToListViewModel)
    viewModelOf(::RecipesViewModel)
    viewModelOf(::RecipeViewModel)
    viewModelOf(::TimersViewModel)
    viewModelOf(::RecipeEditViewModel)
    viewModelOf(::AislesViewModel)
    viewModel { (aisle: CategoryDto?) -> AisleViewModel(aisle, get()) }
    viewModelOf(::IngredientsViewModel)
    viewModel { (ingredient: IngredientDto?) -> IngredientViewModel(ingredient, get(), get()) }
    viewModelOf(::ListsAndShopsViewModel)
    viewModel { (list: ShoppingListSummary?) -> ListViewModel(list, get()) }
    viewModel { (shop: ShopDto?) -> ShopViewModel(shop, get()) }
    viewModelOf(::HouseholdViewModel)
    viewModelOf(::HouseholdFormsViewModel)
    viewModelOf(::ApiKeysViewModel)
    viewModelOf(::ImportViewModel)
    viewModel { (provider: String, action: String) -> ImportFormViewModel(provider, action, get()) }
    viewModelOf(::ImportRunViewModel)
    viewModelOf(::SyncViewModel)
    viewModelOf(::ShareRecipeViewModel)
}

/**
 * Sets up dependency injection. Each platform calls this once, before showing [App].
 * Its [platform] module has what only it can make: `Settings` that are safe for the sign-in, an `HttpClientEngine`, `Alarms`,
 * and `SavedFiles` with a folder to keep them in.
 */
fun startLekker(platform: Module): KoinApplication = startKoin { modules(platform, dataModule(), viewModelModule()) }

/** Opens a recipe at a step, for a timer's notification. */
fun openRecipe(id: Long, step: Int) = KoinPlatform.getKoin().get<RecipeOpener>().open(id, step)
