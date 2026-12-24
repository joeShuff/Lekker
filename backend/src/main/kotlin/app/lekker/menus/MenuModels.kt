package app.lekker.menus

import kotlinx.serialization.Serializable

/** One of a menu's recipes, and the servings of it that go with the menu's number of people. */
@Serializable
data class MenuDish(val recipeId: Long, val servings: Int)

/** Recipes that are cooked together. Their names and photos come from the recipes themselves. */
@Serializable
data class MenuDto(val id: Long, val name: String, val people: Int, val dishes: List<MenuDish>)

@Serializable
data class MenuInput(
    val name: String,
    val people: Int,
    val dishes: List<MenuDish>,
    /** Only for a new menu: meals already on the plan, all in one slot, that become this menu there. Its other dishes are planned with them. */
    val fromMeals: List<Long> = emptyList(),
)

/** Puts a menu on the plan, with every dish scaled from the menu's number of people to [people]. */
@Serializable
data class PlanMenuInput(
    val date: String,
    val slot: String = "dinner",
    val people: Int? = null,
    /** Dishes to leave out this time. */
    val skipRecipes: Set<Long> = emptySet(),
)
