package app.lekker.core

/** The longest name of anything: a recipe, an item, a household. */
const val MAX_NAME = 200

/** The longest text of any other kind, such as a step or a note. */
const val MAX_TEXT = 20_000

/** The biggest amount of anything. Far past any real one, and small enough to add up without overflowing. */
const val MAX_AMOUNT = 1e9

/** The most things one request can add or change at once. */
const val MAX_BATCH = 1000

/** The most photos one recipe or meal can have, and tags one item can have. */
const val MAX_ATTACHED = 100

/** The longest a recipe or one of its steps can take: about ten weeks, for sloe gin and the like. */
const val MAX_MINUTES = 100_000

/** A 400 when [text] is longer than [max], so nothing slow is ever run on text of any length. */
fun checkLength(text: String?, max: Int, what: String) {
    if (text != null && text.length > max) badRequest("$what can be up to $max characters")
}

/** A 400 when [name] is blank, saying what's [missing], or longer than [max]. */
fun checkName(name: String, missing: String, max: Int = MAX_NAME) {
    if (name.isBlank()) badRequest(missing)
    checkLength(name, max, "The name")
}

/** A 400 when there are more than [max] of something, as a list of any length can be too much for the database. */
fun checkCount(items: Collection<*>?, max: Int, what: String) {
    if (items != null && items.size > max) badRequest("You can send up to $max $what")
}

fun checkTags(tags: List<String>?) {
    checkCount(tags, MAX_ATTACHED, "tags")
    tags?.forEach { checkLength(it, MAX_NAME, "A tag") }
}

fun checkMinutes(minutes: Int?) {
    if (minutes == null) return
    if (minutes < 0) badRequest("Times can't be negative")
    if (minutes > MAX_MINUTES) badRequest("Times can be up to $MAX_MINUTES minutes")
}

fun checkAmount(amount: Double?) {
    if (amount != null && amount < 0) badRequest("Amounts can't be negative")
    if (amount != null && !(amount <= MAX_AMOUNT)) badRequest("That amount is too big")
}
