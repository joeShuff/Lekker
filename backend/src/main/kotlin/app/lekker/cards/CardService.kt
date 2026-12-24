package app.lekker.cards

import app.lekker.auth.Ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** The household's loyalty cards. The only way the API reaches this feature's data. */
class CardService(private val events: EventBus) {
    suspend fun list(ctx: Ctx): List<LoyaltyCard> = db { listCards(ctx.householdId) }

    suspend fun add(ctx: Ctx, input: LoyaltyCardInput): LoyaltyCard =
        db { insertCard(ctx.householdId, input) }.also { events.publish(ctx.householdId, CARDS) }

    suspend fun update(ctx: Ctx, id: Long, input: LoyaltyCardInput): LoyaltyCard =
        db { updateCard(ctx.householdId, id, input) }.also { events.publish(ctx.householdId, CARDS) }

    suspend fun delete(ctx: Ctx, id: Long) {
        db { deleteCard(ctx.householdId, id) }
        events.publish(ctx.householdId, CARDS)
    }

    /** Reads the barcode in a photo of a card or a screenshot of a shop's app. The photo isn't kept. */
    suspend fun scan(photo: ByteArray): ScannedCard = withContext(Dispatchers.Default) {
        val image = runCatching { ImageIO.read(ByteArrayInputStream(photo)) }.getOrNull()
            ?: badRequest("Lekker can't open that kind of picture. Try a JPEG or PNG, or type the number")
        readBarcode(image) ?: badRequest("Couldn't find a barcode in that picture. Try again closer and in good light, or type the number")
    }
}
