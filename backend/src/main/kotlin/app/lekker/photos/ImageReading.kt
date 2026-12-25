package app.lekker.photos

import app.lekker.core.badRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** A picture, perhaps read at half size or less, and the size it really is. */
class ReadImage(val image: BufferedImage, val width: Int, val height: Int)

/** An opened picture takes about four bytes a pixel, so few are open at once. */
private val reading = Semaphore(2)

/** More than any phone takes. A small file can claim to be far bigger, and opening it would use all the memory there is. */
private const val MAX_PIXELS = 100_000_000L

/** Above this, only every second, third... row and column is read. */
private const val WHOLE_PIXELS = 25_000_000L

/** Opens a picture and gives it to [use], or null when it's in a format Java can't read. A 400 when it's too big. */
suspend fun <T> readImage(bytes: ByteArray, use: (ReadImage?) -> T): T = reading.withPermit {
    withContext(Dispatchers.IO) { use(openImage(bytes)) }
}

/** For [readImage], and for callers that already limit how many pictures they open at once. */
fun openImage(bytes: ByteArray): ReadImage? = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
    val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
    try {
        reader.input = input
        val (width, height) = runCatching { reader.getWidth(0) to reader.getHeight(0) }.getOrNull() ?: return null
        val pixels = width.toLong() * height
        if (pixels > MAX_PIXELS) badRequest("That picture is too big")
        var every = 1
        while (pixels / (every * every) > WHOLE_PIXELS) every++
        val param = reader.defaultReadParam.apply { setSourceSubsampling(every, every, 0, 0) }
        runCatching { reader.read(0, param) }.getOrNull()?.let { ReadImage(it, width, height) }
    } finally {
        reader.dispose()
    }
}
