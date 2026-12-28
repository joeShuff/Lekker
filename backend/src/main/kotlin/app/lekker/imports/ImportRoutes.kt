package app.lekker.imports

import app.lekker.auth.ctx
import app.lekker.core.longParam
import app.lekker.core.notFound
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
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
        call.respond(imports.connect(ctx, provider, action, call.receiveImportForm()))
    }

    // Multipart: one part per field, named by its id; files as file parts.
    post("/api/import/{provider}/{action}") {
        val ctx = call.ctx()
        val provider = call.parameters["provider"] ?: notFound()
        val action = call.parameters["action"] ?: notFound()
        val files = mutableMapOf<String, File>()
        try {
            val values = call.receiveImportForm(files)
            call.respond(HttpStatusCode.Accepted, imports.start(ctx, provider, action, values, files))
        } finally {
            withContext(Dispatchers.IO) { files.values.forEach { it.delete() } }
        }
    }
}
