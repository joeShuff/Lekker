package app.lekker.photos

import app.lekker.core.AppConfig
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.imageio.ImageIO

const val MAX_PHOTO_BYTES = 20L * 1024 * 1024
private const val FULL_SIZE = 1600
private const val THUMB_SIZE = 480
private const val JPEG = "image/jpeg"

/** Photo files on the data volume, and their rows. The only way the API and importers reach photos. */
class PhotoService(config: AppConfig) {
    private val root = File(config.dataDir, "photos").apply { mkdirs() }

    private fun file(householdId: Long, name: String) = File(File(root, householdId.toString()).apply { mkdirs() }, name)

    /** Saves an image as a JPEG of up to 1600px with a 480px thumbnail, whatever format it came in. A 400 if it can't be read. */
    suspend fun save(householdId: Long, uploadedBy: Long, bytes: ByteArray): Long {
        if (bytes.isEmpty()) badRequest("That file is empty")
        val name = "${UUID.randomUUID()}.jpg"
        val (width, height) = readImage(bytes) { read ->
            if (read == null) badRequest("Lekker can't open that kind of picture. Try a JPEG or PNG")
            val full = scale(read.image, FULL_SIZE)
            ImageIO.write(full, "jpg", file(householdId, name))
            ImageIO.write(scale(full, THUMB_SIZE), "jpg", thumbFile(householdId, name))
            read.width to read.height
        }
        return db { insertPhoto(householdId, uploadedBy, name, JPEG, width, height) }
    }

    /**
     * The stored file for a photo of this household and its content type, or a 404. Photos from before every upload was
     * converted are still in their own format, so the JPEG is made the first time it's asked for. WebP needs that only
     * for the thumbnail, as every browser shows it.
     */
    suspend fun find(householdId: Long, id: Long, thumb: Boolean): Pair<File, String> {
        val photo = db { findPhoto(householdId, id) } ?: notFound()
        val stored = file(householdId, photo.fileName)
        val jpeg = when {
            thumb -> thumbFile(householdId, photo.fileName)
            photo.contentType == "image/webp" -> stored
            else -> file(householdId, photo.fileName.substringBeforeLast('.') + ".jpg")
        }
        if (jpeg != stored && (jpeg.exists() || (photo.contentType != JPEG && makeJpeg(stored, jpeg, if (thumb) THUMB_SIZE else FULL_SIZE)))) return jpeg to JPEG
        if (!stored.exists()) notFound()
        return stored to photo.contentType
    }

    /** Every file kept for these photos of a household, thumbnails too. For backups. */
    fun filesOf(householdId: Long, fileNames: Collection<String>): List<File> {
        val wanted = fileNames.map(::photoBase).toSet()
        return File(root, householdId.toString()).listFiles().orEmpty().filter { photoBase(it.name) in wanted }.sorted()
    }

    /** Puts back a file that [filesOf] gave, for a household being restored. */
    fun putBack(householdId: Long, fileName: String, bytes: ByteArray) = file(householdId, fileName).writeBytes(bytes)

    /** Clears away the photos of a household that couldn't be restored. */
    fun forget(householdId: Long) {
        File(root, householdId.toString()).deleteRecursively()
    }

    private fun thumbFile(householdId: Long, fileName: String) = file(householdId, fileName.substringBeforeLast('.') + ".thumb.jpg")

    /** False if it can't be made. */
    private suspend fun makeJpeg(stored: File, jpeg: File, size: Int): Boolean {
        if (!stored.exists()) return false
        return readImage(stored.readBytes()) { read ->
            if (read == null) return@readImage false
            // Moved into place when it's finished, so nobody is sent half a picture.
            val part = File.createTempFile("photo", null, jpeg.parentFile)
            try {
                ImageIO.write(scale(read.image, size), "jpg", part)
                Files.move(part.toPath(), jpeg.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } finally {
                part.delete()
            }
            true
        }
    }

    private fun scale(src: BufferedImage, max: Int): BufferedImage {
        val ratio = minOf(1.0, max.toDouble() / maxOf(src.width, src.height))
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.color = java.awt.Color.WHITE
        g.fillRect(0, 0, w, h)
        g.drawImage(src, 0, 0, w, h, null)
        g.dispose()
        return out
    }
}

/** What a photo's own file and its thumbnail have in common: the name up to the first dot. */
fun photoBase(fileName: String) = fileName.substringBefore('.')

/** New photos are always JPEGs, but older ones were kept in these formats. */
private val PHOTO_TYPES = setOf(JPEG, "image/heic", "image/heif", "image/webp", "image/avif")

/** Whether a photo's row can have this type, so nothing else is ever sent out as one. */
fun isPhotoType(contentType: String?) = contentType in PHOTO_TYPES

fun photoUrl(id: Long) = "/api/photos/$id"
