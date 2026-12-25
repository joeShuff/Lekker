package app.lekker.client.recipes.ui

import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Session
import app.lekker.client.domain.features
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.recipes.domain.shoppingNote
import app.lekker.client.recipes.domain.toShopFor
import app.lekker.client.shopping.domain.ListLine
import app.lekker.client.shopping.domain.toLine
import app.lekker.client.shopping.ui.MakeOrBuy
import app.lekker.client.ui.watcher
import app.lekker.recipes.RecipeDetail

/** Shopping for one recipe. Its own ingredients do until the server answers, or when there's no signal. */
class RecipeShoppingViewModel(private val recipe: RecipeDetail, servings: Int, plan: PlanRepository, session: Session) : ViewModel() {
    val toBuy = MakeOrBuy(watcher(), recipe.toShopFor(servings)) { making -> plan.recipeIngredients(recipe.id, servings, making) }
    private val checkStock = session.features.freezer
    val lines: List<ListLine>? get() = toBuy.ingredients?.map { it.toLine(recipe.shoppingNote(it), checkStock) }
}
