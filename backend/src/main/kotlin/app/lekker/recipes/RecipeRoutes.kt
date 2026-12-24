package app.lekker.recipes

import app.lekker.auth.ctx
import app.lekker.core.badRequest
import app.lekker.core.longParam
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** The recipe book: list, read, add, change, delete. */
fun Route.recipeRoutes(recipes: RecipeService) {
    get("/api/recipes") {
        call.respond(recipes.list(call.ctx()))
    }

    get("/api/recipe-tags") {
        call.respond(recipes.tags(call.ctx()))
    }

    get("/api/recipe-ingredients") {
        call.respond(recipes.uses(call.ctx()))
    }

    get("/api/recipes/{id}") {
        call.respond(recipes.get(call.ctx(), call.longParam()))
    }

    get("/api/recipes/{id}/pdf") {
        call.respondPdf(recipes.pdf(call.ctx(), call.longParam(), call.pdfServings()))
    }

    post("/api/recipes") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, recipes.create(ctx, call.receive<RecipeInput>()))
    }

    put("/api/recipes/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(recipes.update(ctx, id, call.receive<RecipeInput>()))
    }

    delete("/api/recipes/{id}") {
        recipes.delete(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }
}

/** The servings a PDF is asked for in `?servings=`, or null for the recipe's own. */
fun ApplicationCall.pdfServings(): Int? =
    request.queryParameters["servings"]?.let { it.toIntOrNull() ?: badRequest("Servings must be a whole number") }

suspend fun ApplicationCall.respondPdf(pdf: RecipePdfFile) {
    // Browsers read the UTF-8 name, and turn characters a file name can't have, such as "/", into others.
    val attachment = ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileNameAsterisk, pdf.name)
    response.header(HttpHeaders.ContentDisposition, attachment.toString())
    respondBytes(pdf.bytes, ContentType.Application.Pdf)
}
