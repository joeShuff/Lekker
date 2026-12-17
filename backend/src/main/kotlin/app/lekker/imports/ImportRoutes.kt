package app.lekker.imports

import app.lekker.auth.ctx
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.photos.PhotoStore
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.getRecipe
import app.lekker.recipes.saveRecipe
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
import kotlinx.serialization.Serializable
import java.io.File
import java.net.URI

@Serializable
data class UrlImportRequest(val url: String)

const val MAX_IMPORT_BYTES = 1024L * 1024 * 1024

fun Route.importRoutes(events: EventBus, photos: PhotoStore) {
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
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    importTandoor(ctx.householdId, ctx.userId, tmp, photos) { block -> db(block) }
                }.getOrElse { badRequest("Couldn't read that file: ${it.message}") }
            }
            events.publish(ctx.householdId, "recipes")
            events.publish(ctx.householdId, "ingredients")
            events.publish(ctx.householdId, "categories")
            call.respond(result)
        } finally {
            tmp.delete()
        }
    }

    post("/api/import/url") {
        val ctx = call.ctx()
        val req = call.receive<UrlImportRequest>()
        val scraped = withContext(Dispatchers.IO) { UrlImport.scrape(req.url) }
        val photoId = scraped.imageUrl?.let { img ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val (bytes, type) = UrlImport.fetch(UrlImport.checkUrl(URI(img).toString()), 15 * 1024 * 1024)
                    photos.save(ctx.householdId, bytes, type)
                }.getOrNull()
            }
        }
        val recipe: RecipeDetail = db {
            val id = saveRecipe(ctx.householdId, ctx.userId, scraped.input.copy(photoIds = listOfNotNull(photoId)))
            getRecipe(ctx.householdId, id)
        }
        events.publish(ctx.householdId, "recipes", recipe.id)
        events.publish(ctx.householdId, "ingredients")
        call.respond(HttpStatusCode.Created, recipe)
    }
}
