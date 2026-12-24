package app.lekker.client

import androidx.lifecycle.SavedStateHandle
import app.lekker.client.offline.data.SavedFiles
import app.lekker.client.plan.ui.NewMeal
import app.lekker.client.recipes.domain.Have
import app.lekker.client.stock.ui.Cooked
import app.lekker.client.timers.domain.Alarms
import app.lekker.ingredients.CategoryDto
import app.lekker.ingredients.IngredientDto
import app.lekker.plan.MealDto
import app.lekker.recipes.RecipeDetail
import app.lekker.shopping.ShopDto
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.StockItemDto
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import kotlin.test.Test
import kotlinx.datetime.LocalDateRange
import org.koin.dsl.module
import org.koin.test.verify.verify

/** Koin only finds out that something is missing when it's needed, so look through everything here instead. */
class ModulesTest {
    @Test
    fun everythingInjectedIsProvided() {
        module { includes(dataModule(), domainModule(), viewModelModule()) }.verify(
            extraTypes = listOf(
                // From the platform, and from navigation.
                Settings::class, HttpClientEngine::class, Alarms::class, SavedFiles::class, SavedStateHandle::class,
                // Handed over by the screen.
                Long::class, Int::class, String::class, Have::class, RecipeDetail::class, StockItemDto::class, Cooked::class, NewMeal::class, MealDto::class, LocalDateRange::class,
                CategoryDto::class, IngredientDto::class, ShoppingListSummary::class, ShopDto::class,
            ),
        )
    }
}
