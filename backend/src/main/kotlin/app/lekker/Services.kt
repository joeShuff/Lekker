package app.lekker

import app.lekker.auth.AuthService
import app.lekker.backup.BackupService
import app.lekker.cards.CardService
import app.lekker.core.AppConfig
import app.lekker.core.EventBus
import app.lekker.history.HistoryService
import app.lekker.household.HouseholdService
import app.lekker.imports.ImportService
import app.lekker.ingredients.IngredientService
import app.lekker.photos.PhotoService
import app.lekker.plan.MealPlanService
import app.lekker.rebuy.RebuyService
import app.lekker.recipes.RecipeService
import app.lekker.shopping.ShoppingService
import app.lekker.stock.StockService
import app.lekker.sync.SyncService
import app.lekker.usesoon.UseSoonService

/**
 * One of each service. Routes and MCP tools reach data only through these, so
 * the database stays behind them.
 */
class Services(config: AppConfig, val events: EventBus) {
    val auth = AuthService(config)
    val households = HouseholdService(events)
    val ingredients = IngredientService(events)
    val photos = PhotoService(config)
    val recipes = RecipeService(events, photos)
    val imports = ImportService(config, events, photos)
    val shopping = ShoppingService(events)
    val rebuy = RebuyService(events)
    val stock = StockService(events)
    val plan = MealPlanService(events)
    val useSoon = UseSoonService(events)
    val cards = CardService(events)
    val backups = BackupService(config, events, photos)
    val history = HistoryService()
    val sync = SyncService()
}
