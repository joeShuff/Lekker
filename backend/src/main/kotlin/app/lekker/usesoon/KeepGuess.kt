package app.lekker.usesoon

import app.lekker.ingredients.DEFAULT_CATEGORIES
import app.lekker.ingredients.nameForms

/** Cooked leftovers in the fridge: the Food Standards Agency says to eat them within 48 hours. */
const val LEFTOVER_DAYS = 2

/** Words that mean something isn't fresh, whatever else its name says: chicken stock, tinned tomatoes. */
private val notFresh = listOf(
    "frozen", "tinned", "canned", "tin", "dried", "jar", "jarred", "pickled", "stock", "cube", "granules", "gravy", "powder",
    "sauce", "paste", "puree", "passata", "ketchup", "oil", "vinegar", "seasoning", "chutney", "mustard", "mayonnaise", "extract",
    "crisps", "chips", "chocolate", "biscuit", "cracker", "juice", "tea", "coffee", "jam", "sugar", "flour", "pasta", "noodle", "rice",
    "cereal", "goujon", "nugget", "pizza", "gift", "snack", "sweets", "food", "litter", "soap", "finger",
    "beer", "wine", "toilet", "kitchen", "baking", "paper",
)

/**
 * Roughly how many days something keeps after it's bought. The longest name that fits wins, so
 * "sweet potato" isn't a potato. NULL means it keeps for ages, or may well be a frozen or tinned one.
 */
private val keepDays: Map<String, Int?> = mapOf(
    // Meat and fish
    "chicken" to 2, "turkey" to 2, "duck" to 2, "mince" to 2, "mince pie" to null, "beef" to 3, "steak" to 3, "pork" to 3, "lamb" to 3, "liver" to 1,
    "sausage" to 5, "burger" to 3, "bacon" to 7, "ham" to 4, "gammon" to 5, "chorizo" to 21, "salami" to 14, "pancetta" to 10,
    "fish" to 2, "salmon" to 2, "smoked salmon" to 7, "cod" to 2, "haddock" to 2, "prawn" to 2, "tuna" to null,
    // Dairy, eggs and things from the chiller
    "milk" to 7, "coconut milk" to null, "condensed milk" to null, "evaporated milk" to null,
    "cream" to 5, "ice cream" to null, "sour cream" to 10, "creme fraiche" to 10, "crème fraîche" to 10,
    "yoghurt" to 7, "yogurt" to 7, "quark" to 10, "skyr" to 10,
    "cheese" to 21, "cream cheese" to 14, "cottage cheese" to 7, "mozzarella" to 7, "ricotta" to 7, "mascarpone" to 10,
    "feta" to 21, "halloumi" to 60, "parmesan" to 60, "cheddar" to 28, "egg" to 21, "scotch egg" to 3, "butter" to 30, "peanut butter" to null,
    "tofu" to 14, "houmous" to 5, "hummus" to 5, "quiche" to 5, "coleslaw" to 4,
    // Bread
    "bread" to 5, "loaf" to 5, "roll" to 3, "bun" to 4, "bagel" to 5, "baguette" to 2, "croissant" to 3, "wrap" to 10, "tortilla" to 10,
    "pitta" to 6, "naan" to 6, "crumpet" to 6, "flatbread" to 6,
    // Vegetables and salad
    "salad" to 4, "lettuce" to 5, "rocket" to 4, "spinach" to 4, "watercress" to 4, "cucumber" to 7, "tomato" to 7, "avocado" to 4,
    "spring onion" to 7, "mushroom" to 5, "broccoli" to 5, "cauliflower" to 7, "asparagus" to 4, "green bean" to 5, "courgette" to 7,
    "aubergine" to 7, "red pepper" to 7, "green pepper" to 7, "yellow pepper" to 7, "bell pepper" to 7, "sprout" to 7, "bean sprout" to 3,
    "kale" to 5, "cabbage" to 14, "leek" to 10, "celery" to 10, "fennel" to 7, "pak choi" to 5, "chilli" to 10, "ginger" to 21,
    "parsnip" to 14, "carrot" to 14, "beetroot" to 14, "swede" to 21, "butternut squash" to 30, "potato" to 14, "sweet potato" to 14,
    "onion" to 30, "shallot" to 30, "garlic" to 30, "pea" to null, "sweetcorn" to null,
    "basil" to 5, "coriander" to 5, "parsley" to 6, "mint" to 6, "dill" to 5, "chives" to 6,
    // Fruit
    "berry" to 3, "strawberry" to 3, "raspberry" to 3, "blackberry" to 3, "blueberry" to 7, "grape" to 7, "banana" to 5, "peach" to 4,
    "nectarine" to 4, "plum" to 5, "pear" to 6, "mango" to 5, "melon" to 6, "pineapple" to 5, "kiwi" to 10, "cherry" to 5,
    "apple" to 21, "orange" to 14, "satsuma" to 10, "clementine" to 10, "lemon" to 21, "lime" to 21,
)

/** For names the list above doesn't know: what's typical of the aisle. Only aisles of fresh food are here. */
private val aisleDays = mapOf("fruit & veg" to 7, "bakery" to 4, "meat & fish" to 2, "dairy & eggs" to 10, "chilled" to 5)

private fun words(text: String) = text.lowercase().split(Regex("[\\s,()/-]+")).filter { it.isNotEmpty() }

private val notFreshForms = notFresh.flatMap(::nameForms).toSet()

/** Each known name as the spellings of each of its words, longest names first. */
private val known = keepDays.entries.map { (name, days) -> words(name).map { nameForms(it).toSet() } to days }.sortedByDescending { it.first.size }

/**
 * How many days [name] probably keeps from when it was bought, or null for things not worth
 * mentioning: cupboard and frozen food, toilet paper, and anything we can't tell.
 */
fun guessKeepDays(name: String, note: String?, aisle: String?): Int? {
    val all = words(name)
    if ((all + words(note ?: "")).any { it in notFreshForms }) return null
    val aisleKey = aisle?.trim()?.lowercase()
    // Filed somewhere that isn't fresh food, such as Frozen, Cupboard or Household.
    if (aisleKey != null && aisleKey !in aisleDays && DEFAULT_CATEGORIES.any { it.lowercase() == aisleKey && it != "Other" }) return null
    val match = known.firstOrNull { (phrase, _) ->
        all.windowed(phrase.size).any { part -> part.zip(phrase).all { (word, forms) -> word in forms } }
    }
    return if (match != null) match.second else aisleKey?.let { aisleDays[it] }
}
