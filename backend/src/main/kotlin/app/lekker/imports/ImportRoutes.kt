package app.lekker.imports

import app.lekker.auth.ctx
import app.lekker.core.longParam
import app.lekker.core.notFound
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.jvm.javaio.copyTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

const val MAX_IMPORT_BYTES = 1024L * 1024 * 1024

fun Route.importRoutes(imports: ImportService) {
    get("/api/import/providers") {
        call.ctx()
        call.respond(imports.providers())
    }

    get("/api/import/runs") {
        call.respond(imports.runs(call.ctx()))
    }

    get("/api/import/runs/{id}") {
        call.respond(imports.run(call.ctx(), call.longParam()))
    }

    post("/api/import/runs/{id}/apply") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(HttpStatusCode.Accepted, imports.apply(ctx, id, call.receive<ApplyRequest>().kinds))
    }

    // On a preview: what happens to one source recipe, and the meals that use it.
    put("/api/import/runs/{id}/choices") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(imports.choose(ctx, id, call.receive<RecipeChoiceRequest>()))
    }

    // The Connect step: the fields so far, as multipart like the import itself.
    post("/api/import/{provider}/{action}/connect") {
        val ctx = call.ctx()
        val provider = call.parameters["provider"] ?: notFound()
        val action = call.parameters["action"] ?: notFound()
        val values = mutableMapOf<String, String>()
        call.receiveMultipart().forEachPart { part ->
            val name = part.name
            if (name != null && part is PartData.FormItem) values[name] = part.value
            part.dispose()
        }
        call.respond(imports.connect(ctx, provider, action, values))
    }

    // Multipart: one part per field, named by its id; files as file parts.
    post("/api/import/{provider}/{action}") {
        val ctx = call.ctx()
        val provider = call.parameters["provider"] ?: notFound()
        val action = call.parameters["action"] ?: notFound()
        val values = mutableMapOf<String, String>()
        val files = mutableMapOf<String, File>()
        try {
            call.receiveMultipart(formFieldLimit = MAX_IMPORT_BYTES).forEachPart { part ->
                val name = part.name
                when {
                    name == null -> {}
                    part is PartData.FormItem -> values[name] = part.value
                    part is PartData.FileItem && name !in files -> {
                        val tmp = withContext(Dispatchers.IO) { File.createTempFile("lekker-import", ".upload") }
                        files[name] = tmp
                        withContext(Dispatchers.IO) { tmp.outputStream().use { out -> part.provider().copyTo(out) } }
                    }
                }
                part.dispose()
            }
            call.respond(HttpStatusCode.Accepted, imports.start(ctx, provider, action, values, files))
        } finally {
            withContext(Dispatchers.IO) { files.values.forEach { it.delete() } }
        }
    }
}
