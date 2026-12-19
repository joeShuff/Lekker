package app.lekker.photos

import app.lekker.core.AppConfig
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import kotlinx.serialization.Serializable
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.util.UUID
import javax.imageio.ImageIO

@Serializable
data class PhotoDto(val id: Long, val url: String)

const val MAX_PHOTO_BYTES = 20L * 1024 * 1024
private const val FULL_SIZE = 1600
private const val THUMB_SIZE = 480

/** Photo formats Java can't read, kept as they are. */
private val KEPT_AS_UPLOADED = setOf("image/heic", "image/heif", "image/webp", "image/avif")

/** Photo files on the data volume, and their rows. The only way the API and importers reach photos. */
class PhotoService(config: AppConfig) {
    private val root = File(config.dataDir, "photos").apply { mkdirs() }

    /** Signs photo links that work without signing in, for Home Assistant notifications and dashboards. Kept on the data volume so links outlive restarts. */
    private val linkKey: ByteArray = File(config.dataDir, "photo-link.key").let { f ->
        if (f.length() < 32) f.writeBytes(ByteArray(32).also { SecureRandom().nextBytes(it) })
        f.readBytes()
    }

    private fun file(householdId: Long, name: String) = File(File(root, householdId.toString()).apply { mkdirs() }, name)

    /**
     * Saves an image, shrinking big photos to 1600px JPEGs and writing a 480px thumbnail.
     * Formats Java can't read (HEIC, some WebP) are kept as uploaded.
     */
    suspend fun save(householdId: Long, uploadedBy: Long, bytes: ByteArray, contentType: String?): Long {
        if (bytes.isEmpty()) badRequest("That file is empty")
        val image = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
        val base = UUID.randomUUID().toString()
        val stored: String
        val type: String
        if (image != null) {
            stored = "$base.jpg"
            type = "image/jpeg"
            ImageIO.write(scale(image, FULL_SIZE), "jpg", file(householdId, stored))
            ImageIO.write(scale(image, THUMB_SIZE), "jpg", file(householdId, "$base.thumb.jpg"))
        } else {
            // Only photo formats: an SVG could carry a script that runs when the photo is opened on its own.
            val kept = contentType?.substringBefore(';')?.trim()?.lowercase()
            if (kept !in KEPT_AS_UPLOADED) badRequest("That isn't a photo")
            stored = "$base.${kept!!.substringAfter("image/")}"
            type = kept
            file(householdId, stored).writeBytes(bytes)
        }
        return db { insertPhoto(householdId, uploadedBy, stored, type, image?.width, image?.height) }
    }

    /** The stored file for a photo of this household, or a 404. */
    suspend fun find(householdId: Long, id: Long, thumb: Boolean): Pair<File, String> {
        val photo = db { findPhoto(householdId, id) } ?: notFound()
        val f = resolve(householdId, photo.fileName, thumb)
        if (!f.exists()) notFound()
        return f to photo.contentType
    }

    /** A link to a photo that works without signing in. Anyone with the link can see that one photo. */
    fun sharedUrl(householdId: Long, id: Long) = "${photoUrl(id)}?household=$householdId&sig=${sign(householdId, id)}"

    /** The stored file behind a shared link, or a 404 if the link wasn't made here. */
    suspend fun findShared(householdId: Long, id: Long, sig: String, thumb: Boolean): Pair<File, String> {
        if (!MessageDigest.isEqual(sign(householdId, id).toByteArray(), sig.toByteArray())) notFound()
        return find(householdId, id, thumb)
    }

    private fun sign(householdId: Long, id: Long): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(linkKey, "HmacSHA256")) }
        return mac.doFinal("$householdId:$id".toByteArray()).take(16).joinToString("") { "%02x".format(it) }
    }

    private fun resolve(householdId: Long, fileName: String, thumb: Boolean): File {
        if (thumb && fileName.endsWith(".jpg")) {
            val t = file(householdId, fileName.removeSuffix(".jpg") + ".thumb.jpg")
            if (t.exists()) return t
        }
        return file(householdId, fileName)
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

fun photoUrl(id: Long) = "/api/photos/$id"
