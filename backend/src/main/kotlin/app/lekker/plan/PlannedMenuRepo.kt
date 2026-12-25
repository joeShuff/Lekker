package app.lekker.plan

import app.lekker.core.badRequest
import app.lekker.core.notFound
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.min
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.notInSubQuery
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDate
import kotlin.math.roundToInt

fun checkPeople(people: Int) {
    if (people !in 1..100) badRequest("A menu can be for 1 to 100 people")
}

/** A dish's servings when its menu goes from [from] people to [to]. */
fun scaleServings(servings: Int, from: Int, to: Int): Int = (servings.toDouble() * to / from).roundToInt().coerceIn(1, 100)

/** Starts a menu on the plan, for [groupMeals] to put dishes in. Returns its id. */
fun JdbcTransaction.addPlannedMenu(householdId: Long, menuId: Long, name: String, people: Int): Long =
    PlannedMenus.insertAndGetId {
        it[PlannedMenus.householdId] = householdId
        it[PlannedMenus.menuId] = menuId
        it[PlannedMenus.name] = name
        it[PlannedMenus.people] = people
    }.value

/** Makes meals on the plan the dishes of a planned menu. They have to be in the same slot on the same day. */
fun JdbcTransaction.groupMeals(householdId: Long, mealIds: Set<Long>, plannedMenuId: Long) {
    val rows = MealPlan.selectAll().where { (MealPlan.id inList mealIds) and (MealPlan.householdId eq householdId) }.toList()
    if (rows.size != mealIds.size) badRequest("Some of those meals aren't on the plan any more")
    if (rows.distinctBy { it[MealPlan.date] to it[MealPlan.slot] }.size != 1) badRequest("A menu's dishes have to be for the same meal")
    MealPlan.update({ MealPlan.id inList mealIds }) { it[MealPlan.plannedMenuId] = plannedMenuId }
    tidyPlannedMenus(householdId)
}

/** The dishes of a menu on the plan. */
fun JdbcTransaction.plannedMenuMeals(householdId: Long, id: Long): List<MealDto> {
    val rows = MealPlan.selectAll().where { (MealPlan.plannedMenuId eq id) and (MealPlan.householdId eq householdId) }
        .orderBy(MealPlan.id).toList()
    if (rows.isEmpty()) notFound("That menu isn't on the plan any more")
    return toMeals(rows)
}

/** Forgets planned menus that have no dishes left. */
fun JdbcTransaction.tidyPlannedMenus(householdId: Long) {
    PlannedMenus.deleteWhere {
        (PlannedMenus.householdId eq householdId) and
            (PlannedMenus.id notInSubQuery MealPlan.select(MealPlan.plannedMenuId).where { MealPlan.plannedMenuId.isNotNull() })
    }
}

/** Changes the day, slot or number of people of a whole menu on the plan. */
fun JdbcTransaction.updatePlannedMenu(householdId: Long, id: Long, patch: PlannedMenuPatch) {
    if (patch.slot != null && patch.slot !in SLOTS) badRequest("Slot must be one of ${SLOTS.joinToString()}")
    patch.people?.let { checkPeople(it) }
    val dishes = plannedMenuMeals(householdId, id)
    if (patch.date != null || patch.slot != null) {
        MealPlan.update({ MealPlan.plannedMenuId eq id }) {
            patch.date?.let { d -> it[date] = parseDate(d) }
            patch.slot?.let { s -> it[slot] = s }
        }
    }
    val before = dishes.first().menu!!.people
    if (patch.people != null && patch.people != before) {
        PlannedMenus.update({ PlannedMenus.id eq id }) { it[people] = patch.people }
        dishes.forEach { dish ->
            dish.servings?.let { n -> MealPlan.update({ MealPlan.id eq dish.id }) { it[servings] = scaleServings(n, before, patch.people) } }
        }
    }
}

/** Moves a whole menu to another day, swapping it with the meals in the same slot there if asked. */
fun JdbcTransaction.movePlannedMenu(householdId: Long, id: Long, req: MoveRequest) {
    val dish = plannedMenuMeals(householdId, id).first()
    val from = LocalDate.parse(dish.date)
    val to = parseDate(req.date)
    if (from == to) return
    if (req.swap) swapInto(householdId, to, dish.slot, from)
    MealPlan.update({ MealPlan.plannedMenuId eq id }) { it[date] = to }
}

fun JdbcTransaction.deletePlannedMenu(householdId: Long, id: Long) {
    plannedMenuMeals(householdId, id)
    MealPlan.deleteWhere { (MealPlan.plannedMenuId eq id) and (MealPlan.householdId eq householdId) }
    tidyPlannedMenus(householdId)
}

/** When each saved menu was last eaten, and when it's next planned. */
fun JdbcTransaction.menuDays(householdId: Long, today: LocalDate): List<MenuDays> {
    val last = MealPlan.date.max()
    val next = MealPlan.date.min()
    val ofMenus = MealPlan.join(PlannedMenus, JoinType.INNER, MealPlan.plannedMenuId, PlannedMenus.id)
    val mine = (MealPlan.householdId eq householdId) and PlannedMenus.menuId.isNotNull()
    val eatenOn = ofMenus.select(PlannedMenus.menuId, last).where { mine and eaten(today) }
        .groupBy(PlannedMenus.menuId).associate { it[PlannedMenus.menuId]!! to it[last]!!.toString() }
    val plannedFor = ofMenus.select(PlannedMenus.menuId, next)
        .where { mine and (MealPlan.done neq true) and (MealPlan.date greaterEq today) }
        .groupBy(PlannedMenus.menuId).associate { it[PlannedMenus.menuId]!! to it[next]!!.toString() }
    return (eatenOn.keys + plannedFor.keys).map { MenuDays(it, eatenOn[it], plannedFor[it]) }
}
