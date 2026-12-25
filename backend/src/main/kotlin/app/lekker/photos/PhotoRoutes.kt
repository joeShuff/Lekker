package app.lekker.photos

import app.lekker.auth.ctx
import app.lekker.core.badRequest
import app.lekker.core.longParam
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.utils.io.toByteArray
import java.io.File

fun Route.photoRoutes(photos: PhotoService) {
    post("/api/photos") {
        val ctx = call.ctx()
        val (bytes, type) = call.receivePhoto()
        val id = photos.save(ctx.householdId, ctx.userId, bytes, type)
        call.respond(HttpStatusCode.Created, PhotoDto(id, photoUrl(id)))
    }

    get("/api/photos/{id}") {
        val ctx = call.ctx()
        val photo = photos.find(ctx.householdId, call.longParam(), call.request.queryParameters["size"] == "thumb")
        call.respondPhoto(photo, "private, max-age=31536000, immutable")
    }
}

/** The first file in an upload, and its content type. */
suspend fun ApplicationCall.receivePhoto(): Pair<ByteArray, String?> {
    var photo: Pair<ByteArray, String?>? = null
    receiveMultipart(formFieldLimit = MAX_PHOTO_BYTES).forEachPart { part ->
        if (part is PartData.FileItem && photo == null) photo = part.provider().toByteArray() to part.contentType?.toString()
        part.dispose()
    }
    return photo ?: badRequest("No photo in the upload")
}

/** Sends a photo's file, as found by [PhotoService.find]. */
suspend fun ApplicationCall.respondPhoto(photo: Pair<File, String>, cacheControl: String) {
    val (f, type) = photo
    response.header(HttpHeaders.CacheControl, cacheControl)
    response.header(HttpHeaders.ContentType, ContentType.parse(type).toString())
    respondFile(f)
}
