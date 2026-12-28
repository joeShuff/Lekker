package app.lekker.photos

import app.lekker.core.badRequest
import com.twelvemonkeys.imageio.metadata.jpeg.JPEG
import com.twelvemonkeys.imageio.metadata.jpeg.JPEGSegmentUtil
import com.twelvemonkeys.imageio.metadata.tiff.TIFF
import com.twelvemonkeys.imageio.metadata.tiff.TIFFReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory

/** A picture, perhaps read at half size or less, and the size it really is. */
class ReadImage(val image: BufferedImage, val width: Int, val height: Int)

/** An opened picture takes about four bytes a pixel, so few are open at once. */
private val reading = Semaphore(2)

/** More than any phone takes. A small file can claim to be far bigger, and opening it would use all the memory there is. */
private const val MAX_PIXELS = 100_000_000L

/** Above this, only every second, third... row and column is read. */
private const val WHOLE_PIXELS = 25_000_000L

/** Opens a picture, the right way up, and gives it to [use], or null when it can't be read. A 400 when it's too big. */
suspend fun <T> readImage(bytes: ByteArray, use: (ReadImage?) -> T): T = reading.withPermit {
    withContext(Dispatchers.IO) { use(openImage(bytes) ?: heifToJpeg(bytes)?.let(::openImage)) }
}

/** For [readImage], and for callers that already limit how many pictures they open at once. Doesn't read HEIC or AVIF. */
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
        val image = runCatching { reader.read(0, param) }.getOrNull() ?: return null
        val orientation = exifOrientation(bytes)
        if (orientation < 5) ReadImage(upright(image, orientation), width, height) else ReadImage(upright(image, orientation), height, width)
    } finally {
        reader.dispose()
    }
}

/**
 * How a phone held the camera: 1 is upright, and 2 to 8 are turned or mirrored. Phones save a JPEG as the sensor
 * saw it and note this beside it, and the note is lost when the photo is saved again.
 */
private fun exifOrientation(bytes: ByteArray): Int = runCatching {
    val exif = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { JPEGSegmentUtil.readSegments(it, JPEG.APP1, "Exif") }
    // A spare zero comes between the name and the data.
    val data = exif.first().data().readBytes().drop(1).toByteArray()
    val tags = ImageIO.createImageInputStream(ByteArrayInputStream(data)).use { TIFFReader().read(it) }
    (tags.getEntryById(TIFF.TAG_ORIENTATION).value as Number).toInt()
}.getOrNull()?.takeIf { it in 1..8 } ?: 1

private fun upright(src: BufferedImage, orientation: Int): BufferedImage {
    if (orientation == 1) return src
    val w = src.width.toDouble()
    val h = src.height.toDouble()
    // Where each point (x, y) goes: x' = m00 x + m01 y + m02, y' = m10 x + m11 y + m12, given as m00, m10, m01, m11, m02, m12.
    val move = when (orientation) {
        2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, w, 0.0)
        3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, w, h)
        4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, h)
        5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0)
        6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, h, 0.0)
        7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, h, w)
        else -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, w)
    }
    val out = if (orientation < 5) BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_RGB)
    else BufferedImage(src.height, src.width, BufferedImage.TYPE_INT_RGB)
    val g = out.createGraphics()
    g.drawImage(src, move, null)
    g.dispose()
    return out
}

private val log = LoggerFactory.getLogger("app.lekker.photos.ImageReading")

/** Kilobytes of memory for one conversion. A 48-megapixel photo needs less than 700 MB. */
private const val HEIF_MEMORY = 1_000_000

/**
 * A HEIC or AVIF picture as an upright JPEG, or null if it isn't one or can't be read. Java has no reader for them, so
 * libheif's `heif-convert` does it, as a program of its own so that a broken file can't take the server down with it.
 */
private fun heifToJpeg(bytes: ByteArray): ByteArray? {
    if (bytes.size < 12 || String(bytes, 4, 4, Charsets.ISO_8859_1) != "ftyp") return null
    val dir = createTempDirectory("heif").toFile()
    try {
        dir.resolve("in").writeBytes(bytes)
        val process = ProcessBuilder("sh", "-c", "ulimit -v $HEIF_MEMORY; exec heif-convert -q 92 in out.jpg")
            .directory(dir).redirectErrorStream(true).redirectOutput(dir.resolve("log")).start()
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor()
            log.warn("Converting a photo took too long")
            return null
        }
        // A file with several pictures gives out-1.jpg, out-2.jpg and so on.
        val jpeg = dir.resolve("out.jpg").takeIf { it.exists() } ?: dir.resolve("out-1.jpg").takeIf { it.exists() }
        if (process.exitValue() != 0 || jpeg == null) {
            log.warn("Couldn't convert a photo: {}", dir.resolve("log").readText().trim().take(500))
            return null
        }
        return jpeg.readBytes()
    } catch (e: IOException) {
        log.warn("Couldn't convert a photo", e)
        return null
    } finally {
        dir.deleteRecursively()
    }
}
