package app.lekker.backup

import app.lekker.auth.sessionCtx
import app.lekker.auth.user
import app.lekker.core.badRequest
import app.lekker.core.longParam
import io.ktor.http.ContentDisposition
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.jvm.javaio.copyTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A household's backups. Only for people signed in: an API key shouldn't be able to take everything at once. */
fun Route.backupRoutes(backups: BackupService) {
    get("/api/household/backups") {
        call.respond(backups.list(call.sessionCtx()))
    }

    post("/api/household/backups") {
        call.respond(HttpStatusCode.Created, backups.make(call.sessionCtx()))
    }

    put("/api/household/backups/settings") {
        val ctx = call.sessionCtx()
        call.respond(backups.configure(ctx, call.receive<BackupSettings>()))
    }

    get("/api/household/backups/{id}/file") {
        val (file, name) = backups.download(call.sessionCtx(), call.longParam())
        call.response.header(HttpHeaders.CacheControl, "private, no-store")
        call.response.header(HttpHeaders.ContentDisposition, ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, name).toString())
        call.respondFile(file)
    }

    post("/api/household/backups/{id}/restore") {
        call.respond(HttpStatusCode.Created, backups.restore(call.sessionCtx(), call.longParam()))
    }

    // From a file, which may be from another server. They might not have a household yet.
    post("/api/backups/restore") {
        val user = call.user()
        val upload = withContext(Dispatchers.IO) { File.createTempFile("lekker-backup", ".upload") }
        try {
            var got = false
            call.receiveMultipart(formFieldLimit = MAX_BACKUP_BYTES).forEachPart { part ->
                if (part is PartData.FileItem && !got) {
                    got = true
                    withContext(Dispatchers.IO) { upload.outputStream().use { part.provider().copyTo(it) } }
                }
                part.dispose()
            }
            if (!got) badRequest("Choose a backup file")
            call.respond(HttpStatusCode.Created, backups.restore(user.id, upload))
        } finally {
            withContext(Dispatchers.IO) { upload.delete() }
        }
    }
}
