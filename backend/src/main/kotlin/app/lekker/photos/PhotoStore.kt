package app.lekker.photos

import app.lekker.core.AppConfig
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.core.now
import app.lekker.household.HouseholdMembers
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

@Serializable
data class PhotoDto(val id: Long, val url: String)

const val MAX_PHOTO_BYTES = 20L * 1024 * 1024
private const val FULL_SIZE = 1600
private const val THUMB_SIZE = 480

/** Photo formats Java can't read, kept as they are. */
private val KEPT_AS_UPLOADED = setOf("image/heic", "image/heif", "image/webp", "image/avif")

class PhotoStore(config: AppConfig) {
    private val root = File(config.dataDir, "photos").apply { mkdirs() }

    private fun file(householdId: Long, name: String) = File(File(root, householdId.toString()).apply { mkdirs() }, name)

    /**
     * Saves an image, shrinking big photos to 1600px JPEGs and writing a 480px thumbnail.
     * Formats Java can't read (HEIC, some WebP) are kept as uploaded.
     */
    suspend fun save(householdId: Long, bytes: ByteArray, contentType: String?): Long {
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
        return db {
            Photos.insertAndGetId {
                it[Photos.householdId] = householdId
                it[fileName] = stored
                it[Photos.contentType] = type
                it[width] = image?.width
                it[height] = image?.height
                it[createdAt] = now()
            }.value
        }
    }

    /**
     * The stored file for a photo in any of the user's households, or a 404.
     * Checked by membership rather than one household, because an <img> can't send X-Household.
     */
    suspend fun find(userId: Long, id: Long, thumb: Boolean): Pair<File, String> {
        val row = db {
            Photos.join(HouseholdMembers, JoinType.INNER, Photos.householdId, HouseholdMembers.householdId)
                .selectAll().where { (Photos.id eq id) and (HouseholdMembers.userId eq userId) }.singleOrNull()
        } ?: notFound()
        val f = resolve(row[Photos.householdId], row[Photos.fileName], thumb)
        if (!f.exists()) notFound()
        return f to row[Photos.contentType]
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
