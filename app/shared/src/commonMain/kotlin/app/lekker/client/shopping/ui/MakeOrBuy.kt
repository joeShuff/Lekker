package app.lekker.client.shopping.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.domain.Fetched
import app.lekker.client.ui.Watcher
import app.lekker.plan.PlannedIngredient

/**
 * What to shop for, when an ingredient can be made from another recipe rather than bought. [ask] works it out for the
 * recipes that are being made. Until it first answers, [start] is shown.
 */
class MakeOrBuy(
    private val needed: Watcher<List<PlannedIngredient>>,
    private val start: List<PlannedIngredient>? = null,
    private val ask: (making: Set<Long>) -> Fetched<List<PlannedIngredient>>,
) {
    private var making by mutableStateOf(emptySet<Long>())

    /** What was shown before the last change, to keep until the new answer is in. */
    private var before by mutableStateOf<List<PlannedIngredient>?>(null)

    init {
        needed.watch(ask(making))
    }

    /** Null while it's worked out. */
    val ingredients: List<PlannedIngredient>? get() = needed.current?.value ?: if (making.isEmpty()) start else before

    /** Whether [ingredients] are about to change, so they can't be added yet. */
    val updating: Boolean get() = making.isNotEmpty() && needed.current?.value == null
    val error: String? get() = needed.current?.error?.takeIf { making.isNotEmpty() || ingredients == null }

    /** Makes an ingredient from this recipe, or goes back to buying it. */
    fun make(recipeId: Long, make: Boolean) {
        before = ingredients
        making = if (make) making + recipeId else making - recipeId
        needed.watch(ask(making))
    }
}
