package app.lekker.cards

import app.lekker.core.MAX_TEXT
import app.lekker.core.badRequest
import app.lekker.core.checkLength
import app.lekker.core.checkName
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.shopping.requireShop
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

const val CARDS = "cards"

/** Far more than any card has. */
private const val MAX_NUMBER_LENGTH = 500

/** Every card's barcode is drawn each time they're listed. */
private const val MAX_CARDS = 200

private val COLOUR = Regex("#[0-9A-Fa-f]{6}")

fun JdbcTransaction.listCards(householdId: Long): List<LoyaltyCard> =
    LoyaltyCards.selectAll().where { LoyaltyCards.householdId eq householdId }
        .map { it.toCard() }.sortedBy { it.name.lowercase() }

fun JdbcTransaction.insertCard(householdId: Long, input: LoyaltyCardInput): LoyaltyCard {
    val card = checked(householdId, input)
    if (LoyaltyCards.selectAll().where { LoyaltyCards.householdId eq householdId }.count() >= MAX_CARDS) badRequest("You can keep up to $MAX_CARDS cards")
    val id = LoyaltyCards.insertAndGetId {
        it[LoyaltyCards.householdId] = householdId
        it[createdAt] = now()
        it.fill(card)
    }
    return findCard(householdId, id.value)
}

fun JdbcTransaction.updateCard(householdId: Long, id: Long, input: LoyaltyCardInput): LoyaltyCard {
    val card = checked(householdId, input)
    LoyaltyCards.update({ (LoyaltyCards.id eq id) and (LoyaltyCards.householdId eq householdId) }) { it.fill(card) }
    return findCard(householdId, id)
}

fun JdbcTransaction.deleteCard(householdId: Long, id: Long) {
    LoyaltyCards.deleteWhere { (LoyaltyCards.id eq id) and (LoyaltyCards.householdId eq householdId) }
}

private fun JdbcTransaction.findCard(householdId: Long, id: Long): LoyaltyCard =
    LoyaltyCards.selectAll().where { (LoyaltyCards.id eq id) and (LoyaltyCards.householdId eq householdId) }
        .singleOrNull()?.toCard() ?: notFound()

private fun UpdateBuilder<*>.fill(card: LoyaltyCardInput) {
    this[LoyaltyCards.name] = card.name
    this[LoyaltyCards.number] = card.number
    this[LoyaltyCards.format] = card.format
    this[LoyaltyCards.colour] = card.colour
    this[LoyaltyCards.shopId] = card.shopId
    this[LoyaltyCards.note] = card.note
}

/** Tidies what was typed, and refuses a card that couldn't be shown. */
private fun JdbcTransaction.checked(householdId: Long, input: LoyaltyCardInput): LoyaltyCardInput {
    checkName(input.name, "Give the card a name")
    // Cards print their number in groups, but the barcode has no spaces.
    val number = input.number.filterNot { it.isWhitespace() }.takeIf { n -> n.all { it in '0'..'9' } } ?: input.number.trim()
    if (number.isEmpty()) badRequest("Give the card a number")
    if (number.length > MAX_NUMBER_LENGTH) badRequest("That number is too long")
    if (!COLOUR.matches(input.colour)) badRequest("Colour should look like #00539F")
    input.format?.let { format ->
        val name = CARD_FORMATS[format] ?: badRequest("Unknown kind of barcode")
        drawBarcode(number, format) ?: badRequest("That number doesn't work as this kind of barcode: $name. Check the number, or pick another kind")
    }
    checkLength(input.note, MAX_TEXT, "The note")
    requireShop(householdId, input.shopId)
    return input.copy(name = input.name.trim(), number = number, note = input.note?.trim()?.ifEmpty { null })
}

private fun ResultRow.toCard(): LoyaltyCard {
    val number = this[LoyaltyCards.number]
    val format = this[LoyaltyCards.format]
    return LoyaltyCard(
        id = this[LoyaltyCards.id].value,
        name = this[LoyaltyCards.name],
        number = number,
        format = format,
        colour = this[LoyaltyCards.colour],
        shopId = this[LoyaltyCards.shopId],
        note = this[LoyaltyCards.note],
        bars = format?.let { drawBarcode(number, it) }.orEmpty(),
    )
}
