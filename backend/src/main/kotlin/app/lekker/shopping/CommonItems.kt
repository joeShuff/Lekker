package app.lekker.shopping

import app.lekker.ingredients.Categories
import app.lekker.core.now
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.selectAll

/** Everyday items and the aisle they're usually in, so a new household's list sorts sensibly from day one. */
val COMMON_ITEMS: Map<String, List<String>> = mapOf(
    "Fruit & veg" to listOf(
        "apples", "bananas", "oranges", "lemons", "limes", "grapes", "strawberries", "blueberries", "raspberries", "pears",
        "avocado", "avocados", "tomatoes", "cherry tomatoes", "cucumber", "lettuce", "salad", "spinach", "rocket", "peppers",
        "onions", "red onions", "spring onions", "garlic", "ginger", "potatoes", "sweet potatoes", "carrots", "broccoli",
        "cauliflower", "courgette", "mushrooms", "celery", "leeks", "parsnips", "cabbage", "kale", "green beans", "chillies",
        "fresh herbs", "coriander", "parsley", "basil", "mint", "melon", "pineapple", "mango",
    ),
    "Bakery" to listOf("bread", "rolls", "bagels", "wraps", "tortillas", "pitta", "naan", "croissants", "crumpets", "muffins", "baguette"),
    "Meat & fish" to listOf(
        "chicken", "chicken breasts", "chicken thighs", "mince", "beef mince", "pork mince", "sausages", "bacon", "ham",
        "steak", "pork chops", "lamb", "salmon", "cod", "fish", "prawns", "chorizo",
    ),
    "Dairy & eggs" to listOf(
        "milk", "butter", "cheese", "cheddar", "mozzarella", "parmesan", "feta", "halloumi", "cream", "double cream",
        "single cream", "creme fraiche", "sour cream", "yoghurt", "yogurt", "greek yoghurt", "eggs", "cream cheese",
    ),
    "Chilled" to listOf("hummus", "houmous", "fresh pasta", "pesto", "dips", "orange juice", "juice", "tofu", "coleslaw"),
    "Cupboard" to listOf(
        "pasta", "spaghetti", "rice", "basmati rice", "noodles", "couscous", "flour", "plain flour", "self-raising flour",
        "sugar", "caster sugar", "brown sugar", "oil", "olive oil", "vegetable oil", "vinegar", "chopped tomatoes",
        "passata", "tomato puree", "baked beans", "beans", "kidney beans", "chickpeas", "lentils", "tuna", "coconut milk",
        "stock", "stock cubes", "gravy", "soy sauce", "ketchup", "mayonnaise", "mustard", "honey", "jam", "peanut butter",
        "cereal", "porridge oats", "oats", "tea", "tea bags", "coffee", "biscuits", "baking powder", "yeast",
    ),
    "Herbs & spices" to listOf("salt", "pepper", "black pepper", "paprika", "cumin", "chilli powder", "curry powder", "oregano", "cinnamon", "mixed herbs", "garam masala", "turmeric"),
    "Frozen" to listOf("frozen peas", "peas", "ice cream", "frozen veg", "chips", "oven chips", "fish fingers", "frozen berries", "ice"),
    "Drinks" to listOf("water", "sparkling water", "squash", "beer", "wine", "lemonade", "cola"),
    "Snacks" to listOf("crisps", "chocolate", "nuts", "popcorn", "crackers", "sweets"),
    "Household" to listOf(
        "toilet roll", "kitchen roll", "bin bags", "washing up liquid", "dishwasher tablets", "laundry detergent",
        "fabric softener", "sponges", "foil", "cling film", "baking paper", "batteries", "light bulbs", "nappies",
        "wipes", "baby wipes", "shampoo", "conditioner", "toothpaste", "soap", "shower gel", "deodorant", "tissues", "cleaning spray",
    ),
)

fun JdbcTransaction.seedCommonItems(householdId: Long) {
    val cats = Categories.selectAll().where { Categories.householdId eq householdId }.associate { it[Categories.name] to it[Categories.id].value }
    val rows = COMMON_ITEMS.flatMap { (cat, items) -> cats[cat]?.let { id -> items.map { it to id } } ?: emptyList() }
        .distinctBy { it.first }
    ItemMemory.batchInsert(rows) { (name, catId) ->
        this[ItemMemory.householdId] = householdId
        this[ItemMemory.nameKey] = name
        this[ItemMemory.name] = name.replaceFirstChar { it.uppercase() }
        this[ItemMemory.categoryId] = catId
        this[ItemMemory.uses] = 0
        this[ItemMemory.score] = 0.0
        this[ItemMemory.lastUsed] = now()
    }
}
