package app.lekker.cards

import kotlinx.serialization.Serializable

/** The kinds of barcode a card can have, and what to call them. The commonest first. */
val CARD_FORMATS = mapOf(
    "CODE_128" to "Barcode (Code 128)",
    "EAN_13" to "Barcode (EAN-13)",
    "QR_CODE" to "QR code",
    "AZTEC" to "Aztec code",
    "DATA_MATRIX" to "Data Matrix",
    "PDF_417" to "PDF417",
    "CODE_39" to "Barcode (Code 39)",
    "CODE_93" to "Barcode (Code 93)",
    "ITF" to "Barcode (ITF)",
    "CODABAR" to "Barcode (Codabar)",
    "EAN_8" to "Barcode (EAN-8)",
    "UPC_A" to "Barcode (UPC-A)",
    "UPC_E" to "Barcode (UPC-E)",
)

/** Colours to pick from. Any other works too, so check whether black or white text is readable on it. */
val CARD_COLOURS = listOf("#B8431B", "#B3261E", "#A8326E", "#6B3FA0", "#00539F", "#0B6E75", "#2F6B45", "#4A4A4A")

@Serializable
data class LoyaltyCard(
    val id: Long,
    val name: String,
    /** Exactly what the barcode says. */
    val number: String,
    /** One of [CARD_FORMATS], or null for a card with only a number. */
    val format: String? = null,
    val colour: String,
    /** The shop it's for, if it's one of the household's. */
    val shopId: Long? = null,
    val note: String? = null,
    /**
     * The barcode, ready to draw: rows of squares from the top, "1" for black and "0" for white, without the white edge it needs round it.
     * A striped barcode is a single row, to draw as tall as you like. Empty for a card with only a number.
     */
    val bars: List<String> = emptyList(),
)

@Serializable
data class LoyaltyCardInput(
    val name: String,
    val number: String,
    val format: String? = null,
    val colour: String = CARD_COLOURS.first(),
    val shopId: Long? = null,
    val note: String? = null,
)

/** What a photo of a card says. */
@Serializable
data class ScannedCard(val number: String, val format: String)
