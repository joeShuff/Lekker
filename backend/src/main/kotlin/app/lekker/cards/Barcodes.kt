package app.lekker.cards

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.WriterException
import com.google.zxing.common.HybridBinarizer
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage

/** The longest sides, in pixels, to look for a barcode at. Small is quick and hides noise, big shows thin bars. */
private val SCAN_SIZES = listOf(1000, 1800, 3000)

private val SCAN_HINTS = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to CARD_FORMATS.keys.map(BarcodeFormat::valueOf),
    DecodeHintType.TRY_HARDER to true,
    // Light on dark, such as a screenshot in a dark theme.
    DecodeHintType.ALSO_INVERTED to true,
)

/** The barcode as [LoyaltyCard.bars], or null when [format] can't say [number]. */
fun drawBarcode(number: String, format: String): List<String>? {
    val hints = buildMap<EncodeHintType, Any> {
        put(EncodeHintType.MARGIN, 0)
        // Only when it's needed, as it adds a marker that some scanners don't know.
        if (number.any { it.code > 0xFF }) put(EncodeHintType.CHARACTER_SET, "UTF-8")
    }
    val squares = try {
        MultiFormatWriter().encode(number, BarcodeFormat.valueOf(format), 0, 0, hints)
    } catch (_: IllegalArgumentException) {
        return null
    } catch (_: WriterException) {
        return null
    }
    return List(squares.height) { y -> String(CharArray(squares.width) { x -> if (squares[x, y]) '1' else '0' }) }
}

/** Finds a barcode in a photo or a screenshot, whichever way up it is. */
fun readBarcode(image: BufferedImage): ScannedCard? {
    val longest = maxOf(image.width, image.height)
    for (size in SCAN_SIZES.map { minOf(it, longest) }.distinct()) {
        for (onItsSide in listOf(false, true)) {
            val copy = copy(image, size.toDouble() / longest, onItsSide)
            val pixels = copy.getRGB(0, 0, copy.width, copy.height, null, 0, copy.width)
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(copy.width, copy.height, pixels)))
            try {
                val found = MultiFormatReader().decode(bitmap, SCAN_HINTS)
                return ScannedCard(found.text, found.barcodeFormat.name)
            } catch (_: NotFoundException) {
                // Look again, another way.
            }
        }
    }
    return null
}

/** A copy on white, resized by [scale] and turned a quarter if it's [onItsSide]. */
private fun copy(image: BufferedImage, scale: Double, onItsSide: Boolean): BufferedImage {
    val w = (image.width * scale).toInt().coerceAtLeast(1)
    val h = (image.height * scale).toInt().coerceAtLeast(1)
    val out = if (onItsSide) BufferedImage(h, w, BufferedImage.TYPE_INT_RGB) else BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    val g = out.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.color = Color.WHITE
    g.fillRect(0, 0, out.width, out.height)
    if (onItsSide) g.transform(AffineTransform(0.0, 1.0, -1.0, 0.0, h.toDouble(), 0.0))
    g.drawImage(image, 0, 0, w, h, null)
    g.dispose()
    return out
}
