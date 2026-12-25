package app.lekker.menus

import app.lekker.core.badRequest
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.plan.MealDto
import app.lekker.plan.MealInput
import app.lekker.plan.PlannedIngredient
import app.lekker.plan.ToCook
import app.lekker.plan.addMeal
import app.lekker.plan.addPlannedMenu
import app.lekker.plan.checkPeople
import app.lekker.plan.groupMeals
import app.lekker.plan.ingredientsFor
import app.lekker.plan.meal
import app.lekker.plan.plannedMenuMeals
import app.lekker.plan.scaleServings
import app.lekker.recipes.Recipes
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

const val MENUS = "menus"

private const val MAX_DISHES = 30

fun JdbcTransaction.listMenus(householdId: Long, id: Long? = null): List<MenuDto> {
    val rows = Menus.selectAll().where {
        if (id == null) Menus.householdId eq householdId else (Menus.householdId eq householdId) and (Menus.id eq id)
    }.toList()
    if (rows.isEmpty()) return emptyList()
    val dishes = MenuDishes.selectAll().where { MenuDishes.menuId inList rows.map { it[Menus.id].value } }
        .orderBy(MenuDishes.position to SortOrder.ASC)
        .groupBy({ it[MenuDishes.menuId] }, { MenuDish(it[MenuDishes.recipeId], it[MenuDishes.servings]) })
    return rows.map { MenuDto(it[Menus.id].value, it[Menus.name], it[Menus.people], dishes[it[Menus.id].value].orEmpty()) }
        .sortedBy { it.name.lowercase() }
}

fun JdbcTransaction.getMenu(householdId: Long, id: Long): MenuDto =
    listMenus(householdId, id).singleOrNull() ?: notFound("Menu not found")

private fun JdbcTransaction.validate(householdId: Long, input: MenuInput) {
    if (input.name.isBlank()) badRequest("Give the menu a name")
    checkPeople(input.people)
    if (input.dishes.isEmpty()) badRequest("Add at least one dish")
    if (input.dishes.size > MAX_DISHES) badRequest("A menu can have up to $MAX_DISHES dishes")
    if (input.dishes.any { it.servings !in 1..100 }) badRequest("Servings must be between 1 and 100")
    val ids = input.dishes.map { it.recipeId }
    if (ids.distinct().size != ids.size) badRequest("That recipe is in the menu twice")
    val owned = Recipes.select(Recipes.id).where { (Recipes.id inList ids) and (Recipes.householdId eq householdId) }.count()
    if (owned != ids.size.toLong()) badRequest("Unknown recipe")
}

/** Creates a menu, or replaces one when [id] is given. Returns its id. */
fun JdbcTransaction.saveMenu(householdId: Long, userId: Long?, input: MenuInput, id: Long? = null): Long {
    validate(householdId, input)
    val menuId = if (id == null) {
        Menus.insertAndGetId {
            it[Menus.householdId] = householdId
            it[name] = input.name.trim()
            it[people] = input.people
            it[createdBy] = userId
            it[createdAt] = now()
        }.value
    } else {
        val n = Menus.update({ (Menus.id eq id) and (Menus.householdId eq householdId) }) {
            it[name] = input.name.trim()
            it[people] = input.people
        }
        if (n == 0) notFound("Menu not found")
        MenuDishes.deleteWhere { MenuDishes.menuId eq id }
        id
    }
    MenuDishes.batchInsert(input.dishes.withIndex()) { (i, dish) ->
        this[MenuDishes.menuId] = menuId
        this[MenuDishes.recipeId] = dish.recipeId
        this[MenuDishes.servings] = dish.servings
        this[MenuDishes.position] = i
    }
    if (id == null && input.fromMeals.isNotEmpty()) {
        val meals = input.fromMeals.map { meal(householdId, it) }
        // Dishes added to the menu while saving it join the ones already on the plan.
        val added = input.dishes.filter { d -> meals.none { it.recipeId == d.recipeId } }.map {
            addMeal(householdId, userId, MealInput(meals.first().date, meals.first().slot, recipeId = it.recipeId, servings = it.servings))
        }
        groupMeals(householdId, (input.fromMeals + added).toSet(), addPlannedMenu(householdId, menuId, input.name.trim(), input.people))
    }
    return menuId
}

fun JdbcTransaction.deleteMenu(householdId: Long, id: Long) {
    val n = Menus.deleteWhere { (Menus.id eq id) and (Menus.householdId eq householdId) }
    if (n == 0) notFound("Menu not found")
}

/** Puts a menu's dishes on the plan together. */
fun JdbcTransaction.planMenu(householdId: Long, userId: Long?, id: Long, input: PlanMenuInput): List<MealDto> {
    val menu = getMenu(householdId, id)
    val people = input.people ?: menu.people
    checkPeople(people)
    val dishes = menu.dishes.filter { it.recipeId !in input.skipRecipes }
    if (dishes.isEmpty()) badRequest("Choose at least one dish")
    val planned = addPlannedMenu(householdId, id, menu.name, people)
    val meals = dishes.map {
        addMeal(householdId, userId, MealInput(input.date, input.slot, recipeId = it.recipeId, servings = scaleServings(it.servings, menu.people, people)))
    }
    groupMeals(householdId, meals.toSet(), planned)
    return plannedMenuMeals(householdId, planned)
}

/** What a menu needs for its own number of people, added up. See [ingredientsFor] for [make]. */
fun JdbcTransaction.menuIngredients(householdId: Long, id: Long, make: Set<Long>): List<PlannedIngredient> {
    val servings = getMenu(householdId, id).dishes.associate { it.recipeId to it.servings }
    val recipes = Recipes.selectAll().where { Recipes.id inList servings.keys }.associateBy { it[Recipes.id].value }
    return ingredientsFor(householdId, servings.mapNotNull { (recipeId, n) ->
        recipes[recipeId]?.let { ToCook(recipeId, it[Recipes.name], n.toDouble() / it[Recipes.servings]) }
    }, make)
}
