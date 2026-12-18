package app.lekker.imports

import app.lekker.auth.ctx
import app.lekker.core.badRequest
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.utils.io.jvm.javaio.copyTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun Route.importRoutes(imports: ImportService) {
    post("/api/import/tandoor") {
        val ctx = call.ctx()
        val tmp = withContext(Dispatchers.IO) { File.createTempFile("lekker-import", ".zip") }
        try {
            var got = false
            call.receiveMultipart(formFieldLimit = MAX_IMPORT_BYTES).forEachPart { part ->
                if (part is PartData.FileItem && !got) {
                    withContext(Dispatchers.IO) { tmp.outputStream().use { out -> part.provider().copyTo(out) } }
                    got = true
                }
                part.dispose()
            }
            if (!got) badRequest("Choose your Tandoor export file")
            call.respond(imports.tandoor(ctx, tmp))
        } finally {
            tmp.delete()
        }
    }

    post("/api/import/url") {
        val ctx = call.ctx()
        val req = call.receive<UrlImportRequest>()
        call.respond(HttpStatusCode.Created, imports.url(ctx, req.url))
    }
}
