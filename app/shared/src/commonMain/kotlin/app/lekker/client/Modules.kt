package app.lekker.client

import app.lekker.client.account.data.ApiKeyRepositoryImpl
import app.lekker.client.account.data.HouseholdRepositoryImpl
import app.lekker.client.account.data.ServerRepositoryImpl
import app.lekker.client.account.domain.ApiKeyRepository
import app.lekker.client.account.domain.HouseholdRepository
import app.lekker.client.account.domain.ServerRepository
import app.lekker.client.account.ui.ApiKeysViewModel
import app.lekker.client.account.ui.ChangePasswordViewModel
import app.lekker.client.account.ui.HouseholdFormsViewModel
import app.lekker.client.account.ui.HouseholdViewModel
import app.lekker.client.account.ui.YouViewModel
import app.lekker.client.data.Cache
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.data.PhotosImpl
import app.lekker.client.data.PreferencesImpl
import app.lekker.client.data.SessionImpl
import app.lekker.client.data.SessionStore
import app.lekker.client.data.SyncImpl
import app.lekker.client.data.ThemeSettingImpl
import app.lekker.client.domain.AppScope
import app.lekker.client.domain.Photos
import app.lekker.client.domain.Preferences
import app.lekker.client.domain.Session
import app.lekker.client.domain.Sync
import app.lekker.client.domain.ThemeSetting
import app.lekker.client.imports.data.ImportRepositoryImpl
import app.lekker.client.imports.domain.ImportRepository
import app.lekker.client.imports.ui.ImportFormViewModel
import app.lekker.client.imports.ui.ImportRunViewModel
import app.lekker.client.imports.ui.ImportViewModel
import app.lekker.client.ingredients.data.AisleRepositoryImpl
import app.lekker.client.ingredients.data.IngredientRepositoryImpl
import app.lekker.client.ingredients.domain.AisleRepository
import app.lekker.client.ingredients.domain.IngredientRepository
import app.lekker.client.manage.ui.AisleViewModel
import app.lekker.client.manage.ui.AislesViewModel
import app.lekker.client.manage.ui.IngredientViewModel
import app.lekker.client.manage.ui.IngredientsViewModel
import app.lekker.client.manage.ui.ListViewModel
import app.lekker.client.manage.ui.ListsAndShopsViewModel
import app.lekker.client.manage.ui.ShopViewModel
import app.lekker.client.offline.data.Outbox
import app.lekker.client.offline.data.PendingChangesImpl
import app.lekker.client.offline.domain.PendingChanges
import app.lekker.client.offline.ui.SyncViewModel
import app.lekker.client.plan.data.PlanRepositoryImpl
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.ui.AddMealViewModel
import app.lekker.client.plan.ui.FillWeekViewModel
import app.lekker.client.plan.ui.MealFeedbackViewModel
import app.lekker.client.plan.ui.MealViewModel
import app.lekker.client.plan.ui.PlanShoppingViewModel
import app.lekker.client.plan.ui.PlanViewModel
import app.lekker.client.recipes.data.RecipeRepositoryImpl
import app.lekker.client.recipes.domain.Have
import app.lekker.client.recipes.domain.MarkMadeToday
import app.lekker.client.recipes.domain.RecipeRepository
import app.lekker.client.recipes.ui.FindRecipesViewModel
import app.lekker.client.recipes.ui.IngredientRecipesViewModel
import app.lekker.client.recipes.ui.RecipeEditViewModel
import app.lekker.client.recipes.ui.RecipeSearchViewModel
import app.lekker.client.recipes.ui.RecipeShoppingViewModel
import app.lekker.client.recipes.ui.RecipeViewModel
import app.lekker.client.recipes.ui.RecipesViewModel
import app.lekker.client.recipes.ui.ShareRecipeViewModel
import app.lekker.client.shopping.data.ShoppingRepositoryImpl
import app.lekker.client.shopping.domain.AddToList
import app.lekker.client.shopping.domain.ShoppingRepository
import app.lekker.client.shopping.ui.AddToListViewModel
import app.lekker.client.shopping.ui.ItemHistoryViewModel
import app.lekker.client.shopping.ui.ShoppingViewModel
import app.lekker.client.stock.data.StockRepositoryImpl
import app.lekker.client.stock.domain.StockRepository
import app.lekker.client.stock.ui.AddStockViewModel
import app.lekker.client.stock.ui.Cooked
import app.lekker.client.stock.ui.EditStockViewModel
import app.lekker.client.stock.ui.StockHistoryViewModel
import app.lekker.client.stock.ui.StockViewModel
import app.lekker.client.timers.data.TimersImpl
import app.lekker.client.timers.domain.Timers
import app.lekker.client.timers.ui.TimersViewModel
import app.lekker.client.ui.PageOpener
import app.lekker.client.ui.screens.AuthViewModel
import app.lekker.client.ui.screens.HouseholdSetupViewModel
import app.lekker.client.ui.screens.ServerViewModel
import app.lekker.client.usesoon.data.UseSoonRepositoryImpl
import app.lekker.client.usesoon.domain.UseSoonRepository
import app.lekker.client.usesoon.ui.UseSoonViewModel
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingListSummary
import coil3.ImageLoader
import coil3.PlatformContext
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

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
    singleOf(::Cache)
    singleOf(::PhotosImpl) bind Photos::class
    factory<ImageLoader> { (context: PlatformContext) -> get<PhotosImpl>().loader(context) }
    singleOf(::ShoppingRepositoryImpl) bind ShoppingRepository::class
    singleOf(::StockRepositoryImpl) bind StockRepository::class
    singleOf(::RecipeRepositoryImpl) bind RecipeRepository::class
    singleOf(::PlanRepositoryImpl) bind PlanRepository::class
    singleOf(::IngredientRepositoryImpl) bind IngredientRepository::class
    single<Timers> { TimersImpl(get(), get()) }
    singleOf(::PageOpener)
    singleOf(::UseSoonRepositoryImpl) bind UseSoonRepository::class
    singleOf(::AisleRepositoryImpl) bind AisleRepository::class
    singleOf(::ThemeSettingImpl) bind ThemeSetting::class
    singleOf(::HouseholdRepositoryImpl) bind HouseholdRepository::class
    singleOf(::ApiKeyRepositoryImpl) bind ApiKeyRepository::class
    singleOf(::ImportRepositoryImpl) bind ImportRepository::class
    singleOf(::Outbox)
    singleOf(::PendingChangesImpl) bind PendingChanges::class
    singleOf(::ServerRepositoryImpl) bind ServerRepository::class
}

/** What the app does with more than one of those. */
internal fun domainModule() = module {
    factoryOf(::MarkMadeToday)
    factoryOf(::AddToList)
}

/** One for each screen, made when it opens. */
internal fun viewModelModule() = module {
    viewModelOf(::AppViewModel)
    viewModelOf(::ServerViewModel)
    viewModelOf(::AuthViewModel)
    viewModelOf(::HouseholdSetupViewModel)
    viewModelOf(::YouViewModel)
    viewModelOf(::ChangePasswordViewModel)
    viewModelOf(::ShoppingViewModel)
    viewModelOf(::ItemHistoryViewModel)
    viewModelOf(::StockViewModel)
    viewModelOf(::StockHistoryViewModel)
    viewModel { (cooked: Cooked?) -> AddStockViewModel(cooked, get()) }
    viewModelOf(::EditStockViewModel)
    viewModelOf(::RecipeSearchViewModel)
    viewModelOf(::PlanViewModel)
    viewModelOf(::UseSoonViewModel)
    viewModelOf(::AddMealViewModel)
    viewModelOf(::MealViewModel)
    viewModelOf(::MealFeedbackViewModel)
    viewModelOf(::PlanShoppingViewModel)
    viewModelOf(::FillWeekViewModel)
    viewModelOf(::AddToListViewModel)
    viewModelOf(::RecipesViewModel)
    viewModelOf(::RecipeViewModel)
    viewModelOf(::RecipeShoppingViewModel)
    viewModel { (haves: List<Have>) -> FindRecipesViewModel(haves, get(), get(), get(), get()) }
    viewModelOf(::IngredientRecipesViewModel)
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
    viewModel { (provider: String, action: String, link: String) -> ImportFormViewModel(provider, action, link, get()) }
    viewModelOf(::ImportRunViewModel)
    viewModelOf(::SyncViewModel)
    viewModelOf(::ShareRecipeViewModel)
}

/**
 * Sets up dependency injection. Each platform calls this once, before showing [App].
 * Its [platform] module has what only it can make: `Settings` that are safe for the sign-in, an `HttpClientEngine`, `Alarms`,
 * and `SavedFiles` with a folder to keep them in.
 */
fun startLekker(platform: Module): KoinApplication = startKoin { modules(platform, dataModule(), domainModule(), viewModelModule()) }

/** Opens a recipe at a step, for a timer's notification. */
fun openRecipe(id: Long, step: Int) = KoinPlatform.getKoin().get<PageOpener>().openRecipe(id, step)

/** Opens the import form for what another app shared. */
fun importShared(text: String) = KoinPlatform.getKoin().get<PageOpener>().importShared(text)
