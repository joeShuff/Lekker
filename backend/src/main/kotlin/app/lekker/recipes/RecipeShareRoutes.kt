package app.lekker.recipes

import app.lekker.auth.ctx
import app.lekker.core.longParam
import app.lekker.photos.PhotoService
import app.lekker.photos.respondPhoto
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** Turning a recipe's public link on and off, and reading a recipe through one. */
fun Route.recipeShareRoutes(recipes: RecipeService, photos: PhotoService) {
    get("/api/recipes/{id}/share") {
        call.respond(recipes.share(call.ctx(), call.longParam()))
    }

    post("/api/recipes/{id}/share") {
        call.respond(recipes.startSharing(call.ctx(), call.longParam()))
    }

    delete("/api/recipes/{id}/share") {
        recipes.stopSharing(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    // The only recipe routes without a sign-in: the token in the link decides what can be read.
    get("/api/shared/{token}") {
        call.keepOutOfSearch()
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respond(recipes.shared(call.parameters["token"]!!))
    }

    get("/api/shared/{token}/photos/{id}") {
        call.keepOutOfSearch()
        val id = call.longParam()
        val householdId = recipes.sharedPhotoHousehold(call.parameters["token"]!!, id)
        // An hour, not forever, so photos go soon after sharing stops.
        call.respondPhoto(photos.find(householdId, id, call.request.queryParameters["size"] == "thumb"), "private, max-age=3600")
    }
}

private fun ApplicationCall.keepOutOfSearch() = response.header("X-Robots-Tag", "noindex")
