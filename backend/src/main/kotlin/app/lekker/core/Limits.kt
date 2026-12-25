package app.lekker.core

/** The longest name of anything: a recipe, an item, a household. */
const val MAX_NAME = 200

/** The longest text of any other kind, such as a step or a note. */
const val MAX_TEXT = 20_000

/** The biggest amount of anything. Far past any real one, and small enough to add up without overflowing. */
const val MAX_AMOUNT = 1e9

/** The most things one request can add or change at once. */
const val MAX_BATCH = 1000

/** A 400 when [text] is longer than [max], so nothing slow is ever run on text of any length. */
fun checkLength(text: String?, max: Int, what: String) {
    if (text != null && text.length > max) badRequest("$what can be up to $max characters")
}

fun checkAmount(amount: Double?) {
    if (amount != null && !(amount <= MAX_AMOUNT)) badRequest("That amount is too big")
}
