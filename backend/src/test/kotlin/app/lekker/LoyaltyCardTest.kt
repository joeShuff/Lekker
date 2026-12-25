package app.lekker

import app.lekker.cards.CARD_FORMATS
import app.lekker.cards.LoyaltyCard
import app.lekker.cards.ScannedCard
import app.lekker.cards.drawBarcode
import app.lekker.cards.readBarcode
import app.lekker.household.Invite
import app.lekker.shopping.ShopDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LoyaltyCardTest {
    private val numbers = mapOf(
        "EAN_13" to "5000128000017",
        "EAN_8" to "96385074",
        "UPC_A" to "036000291452",
        "UPC_E" to "01234565",
        "ITF" to "00012345678905",
        "CODABAR" to "A123456789B",
    )

    /** A card on a table: the barcode as the apps draw it, with room round it, optionally on its side or in a dark theme. */
    private fun photo(bars: List<String>, onItsSide: Boolean = false, inverted: Boolean = false): BufferedImage {
        val square = if (bars.size == 1) 4 else 8
        val barHeight = if (bars.size == 1) 200 else square
        val w = bars[0].length * square + 200
        val h = bars.size * barHeight + 200
        val image = if (onItsSide) BufferedImage(h, w, BufferedImage.TYPE_INT_RGB) else BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = if (inverted) Color.BLACK else Color.WHITE
        g.fillRect(0, 0, image.width, image.height)
        g.color = if (inverted) Color.WHITE else Color.BLACK
        bars.forEachIndexed { y, row ->
            row.forEachIndexed { x, c ->
                if (c == '1') {
                    if (onItsSide) g.fillRect(100 + y * barHeight, 100 + x * square, barHeight, square)
                    else g.fillRect(100 + x * square, 100 + y * barHeight, square, barHeight)
                }
            }
        }
        g.dispose()
        return image
    }

    private fun png(image: BufferedImage) = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()

    private suspend fun HttpClient.scan(file: ByteArray): HttpResponse = submitFormWithBinaryData(
        "/api/loyalty-cards/scan",
        formData {
            append("file", file, Headers.build {
                append(HttpHeaders.ContentType, "image/png")
                append(HttpHeaders.ContentDisposition, "filename=\"card.png\"")
            })
        },
    )

    @Test
    fun `every kind of barcode can be drawn and read back`() {
        for (format in CARD_FORMATS.keys) {
            val number = numbers[format] ?: "634004123456789012"
            val bars = assertNotNull(drawBarcode(number, format), format)
            val read = assertNotNull(readBarcode(photo(bars)), format)
            // Codabar's first and last letters only mark its ends, so scanners leave them out.
            assertEquals(ScannedCard(if (format == "CODABAR") "123456789" else number, format), read)
        }
    }

    @Test
    fun `reads a barcode on its side or in a dark theme`() {
        val number = "9826123456789012"
        for (format in listOf("CODE_128", "QR_CODE")) {
            val bars = assertNotNull(drawBarcode(number, format))
            assertEquals(ScannedCard(number, format), readBarcode(photo(bars, onItsSide = true)))
            assertEquals(ScannedCard(number, format), readBarcode(photo(bars, inverted = true)))
        }
        assertNull(readBarcode(BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB)))
    }

    @Test
    fun `adds, changes and deletes cards`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Tesco")).single()
        val added = joe.postJson<LoyaltyCard>(
            "/api/loyalty-cards",
            mapOf("name" to " Clubcard ", "number" to "6340 0412 3456 789", "format" to "CODE_128", "colour" to "#00539F", "shopId" to shop.id, "note" to " "),
        )
        assertEquals("Clubcard", added.name)
        assertEquals("634004123456789", added.number)
        assertEquals(shop.id, added.shopId)
        assertNull(added.note)
        assertEquals(1, added.bars.size)

        joe.postJson<LoyaltyCard>("/api/loyalty-cards", mapOf("name" to "boots", "number" to "AB 12"))
        val cards = joe.getJson<List<LoyaltyCard>>("/api/loyalty-cards")
        assertEquals(listOf("boots", "Clubcard"), cards.map { it.name })
        assertEquals("AB 12", cards[0].number)
        assertEquals(emptyList(), cards[0].bars)

        val changed = joe.putJson<LoyaltyCard>("/api/loyalty-cards/${added.id}", mapOf("name" to "Clubcard", "number" to "123", "format" to "QR_CODE", "note" to "Joe's"))
        assertEquals("Joe's", changed.note)
        assertNull(changed.shopId)
        assertEquals(changed.bars.size, changed.bars[0].length)

        joe.deleteOk("/api/loyalty-cards/${added.id}")
        assertEquals(1, joe.getJson<List<LoyaltyCard>>("/api/loyalty-cards").size)
    }

    @Test
    fun `deleting a shop keeps its card`() = lekkerTest {
        val joe = signedIn()
        val shop = joe.postJson<List<ShopDto>>("/api/shops", mapOf("name" to "Tesco")).single()
        joe.postJson<LoyaltyCard>("/api/loyalty-cards", mapOf("name" to "Clubcard", "number" to "1", "shopId" to shop.id))
        joe.deleteOk("/api/shops/${shop.id}")
        assertNull(joe.getJson<List<LoyaltyCard>>("/api/loyalty-cards").single().shopId)
    }

    @Test
    fun `refuses cards that couldn't be shown`() = lekkerTest {
        val joe = signedIn()
        val good = mapOf("name" to "Nectar", "number" to "5000128000017", "format" to "EAN_13")
        for (bad in listOf(
            good + ("name" to " "),
            good + ("number" to " "),
            good + ("number" to "5000128000018"),
            good + ("format" to "MAXICODE"),
            good + ("colour" to "red"),
            good + ("shopId" to 99),
        )) {
            assertEquals(HttpStatusCode.BadRequest, joe.post("/api/loyalty-cards") { jsonBody(bad) }.status, "$bad")
        }
        joe.postJson<LoyaltyCard>("/api/loyalty-cards", good)
    }

    @Test
    fun `cards belong to the household`() = lekkerTest {
        val joe = signedIn()
        val card = joe.postJson<LoyaltyCard>("/api/loyalty-cards", mapOf("name" to "Nectar", "number" to "1"))
        val code = joe.postJson<Invite>("/api/household/invites").code
        val sam = signedIn("sam@example.com", "Sam", inviteCode = code)
        assertEquals(listOf(card), sam.getJson<List<LoyaltyCard>>("/api/loyalty-cards"))

        val other = signedIn("other@example.com", "Other", household = null, inviteCode = joe.postJson<Invite>("/api/household/invites").code)
        other.postJson<app.lekker.auth.MeResponse>("/api/households", mapOf("name" to "Elsewhere"))
        assertEquals(emptyList(), other.getJson<List<LoyaltyCard>>("/api/loyalty-cards"))
        assertEquals(HttpStatusCode.NotFound, other.put("/api/loyalty-cards/${card.id}") { jsonBody(mapOf("name" to "Mine", "number" to "2")) }.status)
        other.delete("/api/loyalty-cards/${card.id}")
        assertEquals(listOf(card), joe.getJson<List<LoyaltyCard>>("/api/loyalty-cards"))
    }

    @Test
    fun `reads a card from a photo`() = lekkerTest {
        val joe = signedIn()
        val bars = assertNotNull(drawBarcode("9826123456789012", "CODE_128"))
        assertEquals(ScannedCard("9826123456789012", "CODE_128"), joe.scan(png(photo(bars))).ensureOk().body())

        val blank = joe.scan(png(BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB)))
        assertEquals(HttpStatusCode.BadRequest, blank.status)
        assertContains(blank.bodyAsText(), "Couldn't find a barcode")
        assertEquals(HttpStatusCode.BadRequest, joe.scan("not a picture".toByteArray()).status)
        assertEquals(HttpStatusCode.Unauthorized, newClient().scan(png(photo(bars))).status)
    }
}
