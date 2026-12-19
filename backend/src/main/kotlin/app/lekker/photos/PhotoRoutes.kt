package app.lekker.photos

import app.lekker.auth.ctx
import app.lekker.core.badRequest
import app.lekker.core.longParam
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

fun Route.photoRoutes(photos: PhotoService) {
    post("/api/photos") {
        val ctx = call.ctx()
        var saved: Long? = null
        call.receiveMultipart(formFieldLimit = MAX_PHOTO_BYTES).forEachPart { part ->
            if (part is PartData.FileItem && saved == null) {
                val bytes = part.provider().toByteArray()
                saved = photos.save(ctx.householdId, ctx.userId, bytes, part.contentType?.toString())
            }
            part.dispose()
        }
        val id = saved ?: badRequest("No photo in the upload")
        call.respond(HttpStatusCode.Created, PhotoDto(id, photoUrl(id)))
    }

    get("/api/photos/{id}") {
        val id = call.longParam()
        val thumb = call.request.queryParameters["size"] == "thumb"
        val sig = call.request.queryParameters["sig"]
        val household = call.request.queryParameters["household"]?.toLongOrNull()
        // A shared link (see PhotoService.sharedUrl) works without signing in.
        val (f, type) = if (sig != null && household != null) photos.findShared(household, id, sig, thumb)
            else photos.find(call.ctx().householdId, id, thumb)
        call.response.header(HttpHeaders.CacheControl, "private, max-age=31536000, immutable")
        call.response.header(HttpHeaders.ContentType, ContentType.parse(type).toString())
        call.respondFile(f)
    }
}
