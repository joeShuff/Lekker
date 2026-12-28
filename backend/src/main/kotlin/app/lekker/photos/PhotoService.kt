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

/** Photo formats Java can't read, kept as they are. */
private val KEPT_AS_UPLOADED = setOf("image/heic", "image/heif", "image/webp", "image/avif")

/** Photo files on the data volume, and their rows. The only way the API and importers reach photos. */
class PhotoService(config: AppConfig) {
    private val root = File(config.dataDir, "photos").apply { mkdirs() }

    private fun file(householdId: Long, name: String) = File(File(root, householdId.toString()).apply { mkdirs() }, name)

    /**
     * Saves an image, shrinking big photos to 1600px JPEGs and writing a 480px thumbnail.
     * Formats Java can't read (HEIC, AVIF) are kept as uploaded.
     */
    suspend fun save(householdId: Long, uploadedBy: Long, bytes: ByteArray, contentType: String?): Long {
        if (bytes.isEmpty()) badRequest("That file is empty")
        val base = UUID.randomUUID().toString()
        val size = readImage(bytes) { read ->
            if (read == null) return@readImage null
            val full = scale(read.image, FULL_SIZE)
            ImageIO.write(full, "jpg", file(householdId, "$base.jpg"))
            ImageIO.write(scale(full, THUMB_SIZE), "jpg", thumbFile(householdId, "$base.jpg"))
            read.width to read.height
        }
        val stored: String
        val type: String
        if (size != null) {
            stored = "$base.jpg"
            type = "image/jpeg"
        } else {
            // Only photo formats: an SVG could carry a script that runs when the photo is opened on its own.
            val kept = contentType?.substringBefore(';')?.trim()?.lowercase()
            if (kept !in KEPT_AS_UPLOADED) badRequest("That isn't a photo")
            stored = "$base.${kept!!.substringAfter("image/")}"
            type = kept
            file(householdId, stored).writeBytes(bytes)
        }
        return db { insertPhoto(householdId, uploadedBy, stored, type, size?.first, size?.second) }
    }

    /** The stored file for a photo of this household and its content type, or a 404. */
    suspend fun find(householdId: Long, id: Long, thumb: Boolean): Pair<File, String> {
        val photo = db { findPhoto(householdId, id) } ?: notFound()
        val full = file(householdId, photo.fileName)
        if (thumb) {
            val small = thumbFile(householdId, photo.fileName)
            if (small.exists() || (photo.contentType == "image/webp" && makeThumb(full, small))) return small to "image/jpeg"
        }
        if (!full.exists()) notFound()
        return full to photo.contentType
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

    /** WebP photos saved before Java could read them have no thumbnail until it's first asked for. False if it can't be made. */
    private suspend fun makeThumb(full: File, thumb: File): Boolean {
        if (!full.exists()) return false
        return readImage(full.readBytes()) { read ->
            if (read == null) return@readImage false
            // Moved into place when it's finished, so nobody is sent half a picture.
            val part = File.createTempFile("thumb", null, thumb.parentFile)
            try {
                ImageIO.write(scale(read.image, THUMB_SIZE), "jpg", part)
                Files.move(part.toPath(), thumb.toPath(), StandardCopyOption.ATOMIC_MOVE)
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

/** Whether Lekker keeps photos of this type, so nothing else is ever sent out as one. */
fun isPhotoType(contentType: String?) = contentType == "image/jpeg" || contentType in KEPT_AS_UPLOADED

fun photoUrl(id: Long) = "/api/photos/$id"
