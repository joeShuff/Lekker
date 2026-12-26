package app.lekker.client.plan.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.domain.Preferences
import app.lekker.client.domain.Session
import app.lekker.client.domain.features
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.plan.KeptSuggestion
import app.lekker.plan.MealInput
import app.lekker.plan.NightKind
import app.lekker.plan.SuggestNight
import app.lekker.plan.SuggestRequest
import app.lekker.plan.SuggestedMeal
import kotlin.random.Random
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

private const val FAVOURITES = "fillWeek.favourites"
private const val PORTIONS = "fillWeek.portions"

/** How many people to cook for when there are visitors, unless the recipe makes more. */
private const val VISITORS = 6

/** Suggests a dinner for each empty night of [days]. Nothing joins the plan until it's accepted. */
class FillWeekViewModel(private val days: LocalDateRange, private val plan: PlanRepository, private val preferences: Preferences, private val session: Session) : ViewModel() {
    val today = today()
    private val planned = watch(plan.meals(days))

    /** The nights without a dinner. Null until we know what's planned. */
    val nights: List<LocalDate>?
        get() = planned.value?.filter { it.slot == "dinner" }?.map { it.day }?.toSet()?.let { taken -> days.filter { it >= today && it !in taken } }

    private var kinds by mutableStateOf(emptyMap<LocalDate, NightKind>())

    fun kind(night: LocalDate) = kinds[night] ?: NightKind.NORMAL

    fun setKind(night: LocalDate, kind: NightKind) {
        kinds = kinds + (night to kind)
    }

    /** How many old favourites to bring back in a week, remembered on this phone. */
    var favourites by mutableStateOf(preferences[FAVOURITES]?.toInt() ?: 1)
        private set

    /** How many portions a dinner from the freezer takes, remembered on this phone. */
    var portions by mutableStateOf(preferences[PORTIONS]?.toInt() ?: 2)
        private set

    fun chooseFavourites(number: Int) {
        favourites = number
        preferences[FAVOURITES] = number.toLong()
    }

    fun choosePortions(number: Int) {
        portions = number
        preferences[PORTIONS] = number.toLong()
    }

    /** What was suggested. Null while they're still saying what the nights are like. */
    private var picks by mutableStateOf<Map<LocalDate, SuggestedMeal>?>(null)
    val choosingNights: Boolean get() = picks == null

    var locked by mutableStateOf(emptySet<LocalDate>())
        private set

    /** Nights left empty on purpose. */
    var removed by mutableStateOf(emptySet<LocalDate>())
        private set

    /** Turned down since this was opened, so they don't come straight back. */
    private var avoidRecipes = emptySet<Long>()
    private var avoidStock = emptySet<Long>()

    /** How many to cook for on nights with visitors. */
    private var servings by mutableStateOf(emptyMap<LocalDate, TextFieldState>())

    fun servingsBox(night: LocalDate): TextFieldState? = servings[night].takeIf { kind(night) == NightKind.VISITORS }

    /** The nights to find a dinner for. */
    val open: List<LocalDate> get() = nights.orEmpty().filter { kind(it) != NightKind.OUT && it !in removed }
    private val unlocked get() = open.filter { it !in locked }
    val canTryAgain: Boolean get() = unlocked.isNotEmpty()

    fun suggestion(night: LocalDate): SuggestedMeal? = if (night in open) picks?.get(night) else null

    val chosen: List<SuggestedMeal> get() = open.mapNotNull { picks?.get(it) }

    val suggesting = action()

    fun suggest() = ask(open)

    /** Finds others for the nights that aren't locked. */
    fun tryAgain() = ask(unlocked, seed = Random.nextInt(1, 1_000_000))

    /** Finds something else for one night. */
    fun swap(meal: SuggestedMeal) {
        val batch = meal.stockItemId
        if (batch != null) avoidStock = avoidStock + batch else avoidRecipes = avoidRecipes + setOfNotNull(meal.recipeId)
        ask(listOf(meal.day))
    }

    /** Asks for dinners on these nights, fitting them round the ones that are staying. */
    private fun ask(some: List<LocalDate>, seed: Int = 0) = suggesting.run {
        val staying = chosen.filter { it.day !in some }
        val found = plan.suggest(
            SuggestRequest(
                nights = some.map { SuggestNight(it.toString(), kind(it)) },
                keep = staying.map { KeptSuggestion(it.date, it.recipeId, it.stockItemId) },
                avoidRecipes = avoidRecipes,
                avoidStock = avoidStock,
                favourites = favourites,
                portions = portions,
                freezer = session.features.freezer,
                seed = seed,
            ),
        )
        servings = servings + found.associate { it.day to TextFieldState(it.servings.coerceAtLeast(if (kind(it.day) == NightKind.VISITORS) VISITORS else 1).toString()) }
        picks = (staying + found).associateBy { it.day }
    }

    fun toggleLock(night: LocalDate) {
        locked = if (night in locked) locked - night else locked + night
    }

    fun remove(night: LocalDate) {
        removed = removed + night
        locked = locked - night
    }

    fun undoRemove(night: LocalDate) {
        removed = removed - night
        // Trying again while it was empty dropped its suggestion.
        if (picks?.get(night) == null) ask(listOf(night))
    }

    fun changeNights() {
        picks = null
        locked = emptySet()
        removed = emptySet()
        suggesting.clearError()
    }

    val adding = action()

    fun accept() = adding.run {
        plan.addAll(
            chosen.map { meal ->
                MealInput(
                    meal.date,
                    recipeId = meal.recipeId.takeIf { meal.stockItemId == null },
                    stockItemId = meal.stockItemId,
                    servings = servingsBox(meal.day)?.string?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: meal.servings,
                )
            },
        )
    }
}
