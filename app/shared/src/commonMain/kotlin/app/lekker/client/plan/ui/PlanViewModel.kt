package app.lekker.client.plan.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.saveable
import app.lekker.client.domain.Preferences
import app.lekker.client.domain.Session
import app.lekker.client.domain.features
import app.lekker.client.domain.lowerFirst
import app.lekker.client.domain.plus
import app.lekker.client.domain.today
import app.lekker.client.plan.domain.PlanRepository
import app.lekker.client.plan.domain.day
import app.lekker.client.ui.watch
import app.lekker.client.ui.watcher
import app.lekker.client.usesoon.domain.UseSoonRepository
import app.lekker.client.usesoon.domain.shownWith
import app.lekker.plan.MealDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange

private const val DAYS = "plan.days"
val dayOptions = listOf(3, 5, 7, 10, 14, 21, 28)

/** A meal dropped on a day that already has one in the same slot. */
class Clash(val meal: MealDto, val day: LocalDate, val others: List<MealDto>)

/** The meals planned for the coming days. */
class PlanViewModel(
    private val plan: PlanRepository,
    useSoon: UseSoonRepository,
    private val preferences: Preferences,
    private val session: Session,
    saved: SavedStateHandle,
) : ViewModel() {
    var today by mutableStateOf(today())
        private set

    /** The first day to show, or null for today, whichever day that is by then. */
    private var startText by saved.saveable { mutableStateOf<String?>(null) }

    /** How many days to show. */
    var count by mutableStateOf(preferences[DAYS]?.toInt()?.takeIf { it in dayOptions } ?: 7)
        private set

    val days: LocalDateRange get() = (startText?.let(LocalDate::parse) ?: today).let { it..it + (count - 1) }

    private val shown = watcher<List<MealDto>>()

    /** Null while they load. */
    val meals: List<MealDto>? get() = shown.current?.value
    val error: String? get() = shown.current?.error

    private val soon = watch(useSoon.list())

    /** What a meal uses that would otherwise be getting old. */
    fun usesUp(meal: MealDto): List<String> = soon.value?.items.orEmpty().shownWith(session.features).filter { it.meal?.id == meal.id }.map { lowerFirst(it.name) }

    init {
        fetch()
    }

    private fun fetch() = shown.watch(plan.meals(days))

    /** The page is on screen again, maybe on another day. */
    fun returned() {
        today = today()
        fetch()
    }

    fun show(day: LocalDate) {
        startText = day.toString().takeIf { day != today }
        fetch()
    }

    fun showEarlier() = show(days.start + -count)

    fun showLater() = show(days.start + count)

    fun showDays(number: Int) {
        count = number
        preferences[DAYS] = number.toLong()
        fetch()
    }

    /** The day we're adding a meal to. */
    var addingOn by mutableStateOf<LocalDate?>(null)

    /** Whether we're suggesting dinners for the empty nights, which only makes sense for days to come. */
    var filling by mutableStateOf(false)
    val canFill: Boolean get() = meals != null && days.endInclusive >= today

    /** Whether we're shopping for the plan. */
    var shopping by mutableStateOf(false)

    private var opened by mutableStateOf<MealDto?>(null)

    /** The meal whose details are open: the latest copy, so a comment or photo that was just added shows straight away. */
    val openMeal: MealDto? get() = opened?.let { open -> meals?.find { it.id == open.id } ?: open }

    fun open(meal: MealDto) {
        opened = meal
    }

    fun closeMeal() {
        opened = null
    }

    var clash by mutableStateOf<Clash?>(null)
        private set

    /** Moves a meal to another day, after asking what to do if there's one there already. */
    fun drop(meal: MealDto, day: LocalDate) {
        if (day == meal.day) return
        val others = meals.orEmpty().filter { it.day == day && it.slot == meal.slot }
        if (others.isEmpty()) move(meal, day, swap = false) else clash = Clash(meal, day, others)
    }

    /** Swaps the clashing meals, or has them all on the same day. */
    fun settleClash(swap: Boolean) {
        clash?.let { move(it.meal, it.day, swap) }
        clash = null
    }

    fun cancelMove() {
        clash = null
    }

    private fun move(meal: MealDto, day: LocalDate, swap: Boolean) = plan.move(meal, day, swap)
}
