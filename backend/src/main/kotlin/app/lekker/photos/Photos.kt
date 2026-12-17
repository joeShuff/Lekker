package app.lekker.photos

import app.lekker.auth.ctx
import app.lekker.core.AppConfig
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.core.now
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.utils.io.toByteArray
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

object Photos : LongIdTable("photos") {
    val householdId = long("household_id")
    val fileName = text("file_name")
    val contentType = text("content_type")
    val width = integer("width").nullable()
    val height = integer("height").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

@Serializable
data class PhotoDto(val id: Long, val url: String)

const val MAX_PHOTO_BYTES = 20L * 1024 * 1024
private const val FULL_SIZE = 1600
private const val THUMB_SIZE = 480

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
            if (contentType == null || !contentType.startsWith("image/")) badRequest("That isn't an image")
            val ext = contentType.substringAfter("image/").substringBefore(';').filter { it.isLetterOrDigit() }.ifEmpty { "img" }
            stored = "$base.$ext"
            type = contentType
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

    fun resolve(householdId: Long, fileName: String, thumb: Boolean): File {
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

fun Route.photoRoutes(store: PhotoStore) {
    post("/api/photos") {
        val ctx = call.ctx()
        var saved: Long? = null
        call.receiveMultipart(formFieldLimit = MAX_PHOTO_BYTES).forEachPart { part ->
            if (part is PartData.FileItem && saved == null) {
                val bytes = part.provider().toByteArray()
                saved = store.save(ctx.householdId, bytes, part.contentType?.toString())
            }
            part.dispose()
        }
        val id = saved ?: badRequest("No photo in the upload")
        call.respond(HttpStatusCode.Created, PhotoDto(id, photoUrl(id)))
    }

    get("/api/photos/{id}") {
        val ctx = call.ctx()
        val id = call.parameters["id"]?.toLongOrNull() ?: notFound()
        val row = db {
            Photos.selectAll().where { (Photos.id eq id) and (Photos.householdId eq ctx.householdId) }.singleOrNull()
        } ?: notFound()
        val f = store.resolve(ctx.householdId, row[Photos.fileName], call.request.queryParameters["size"] == "thumb")
        if (!f.exists()) notFound()
        call.response.header(HttpHeaders.CacheControl, "private, max-age=31536000, immutable")
        call.response.header(HttpHeaders.ContentType, ContentType.parse(row[Photos.contentType]).toString())
        call.respondFile(f)
    }
}
