package app.lekker.imports

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.ingredients.CATEGORIES
import app.lekker.ingredients.INGREDIENTS
import app.lekker.photos.PhotoStore
import app.lekker.recipes.RECIPES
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

fun Route.importRoutes(events: EventBus, photos: PhotoStore) {
    val importer = Importer(photos)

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
            val result = importer.tandoor(ctx, tmp)
            events.publish(ctx.householdId, RECIPES)
            events.publish(ctx.householdId, INGREDIENTS)
            events.publish(ctx.householdId, CATEGORIES)
            call.respond(result)
        } finally {
            tmp.delete()
        }
    }

    post("/api/import/url") {
        val ctx = call.ctx()
        val req = call.receive<UrlImportRequest>()
        val recipe = importer.url(ctx, req.url)
        events.publish(ctx.householdId, RECIPES, recipe.id)
        events.publish(ctx.householdId, INGREDIENTS)
        call.respond(HttpStatusCode.Created, recipe)
    }
}
