package app.lekker.recipes

import app.lekker.auth.ctx
import app.lekker.auth.sessionCtx
import app.lekker.core.AppConfig
import app.lekker.core.longParam
import app.lekker.photos.PhotoService
import app.lekker.photos.respondPhoto
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post

/** Turning a recipe's public link on and off, and reading a recipe through one. */
fun Route.recipeShareRoutes(config: AppConfig, recipes: RecipeService, photos: PhotoService) {
    get("/api/recipes/{id}/share") {
        call.respond(recipes.share(call.ctx(), call.longParam()))
    }

    // Only for people, not API keys: a public link would outlive a leaked key.
    post("/api/recipes/{id}/share") {
        call.respond(recipes.startSharing(call.sessionCtx(), call.longParam()))
    }

    patch("/api/recipes/{id}/share") {
        val ctx = call.sessionCtx()
        val id = call.longParam()
        call.respond(recipes.changeShare(ctx, id, call.receive<RecipeShareInput>()))
    }

    delete("/api/recipes/{id}/share") {
        recipes.stopSharing(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    // The only recipe routes without a sign-in: the token in the link decides what can be read.
    get("/api/shared/{token}") {
        call.keepOutOfSearch()
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respond(recipes.shared(call.shareToken(), call.shareKey()))
    }

    get("/api/shared/{token}/pdf") {
        call.keepOutOfSearch()
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respondPdf(recipes.sharedPdf(call.shareToken(), call.shareKey(), call.pdfServings()))
    }

    // The key goes in a cookie because the page's photos have to send it too. It's only sent for this one recipe.
    post("/api/shared/{token}/unlock") {
        val token = call.shareToken()
        val key = recipes.unlockShare(token, call.receive<SharePassword>().password)
        call.response.cookies.append(
            Cookie(
                name = SHARE_COOKIE,
                value = key,
                maxAge = 30 * 24 * 3600,
                path = "/api/shared/$token",
                httpOnly = true,
                secure = config.secureCookies,
                extensions = mapOf("SameSite" to "Lax"),
            ),
        )
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/shared/{token}/photos/{id}") {
        call.keepOutOfSearch()
        val id = call.longParam()
        val householdId = recipes.sharedPhotoHousehold(call.shareToken(), call.shareKey(), id)
        // An hour, not forever, so photos go soon after sharing stops.
        call.respondPhoto(photos.find(householdId, id, call.request.queryParameters["size"] == "thumb"), "private, max-age=3600")
    }
}

private const val SHARE_COOKIE = "lekker_share"

private fun ApplicationCall.shareToken() = parameters["token"]!!
private fun ApplicationCall.shareKey() = request.cookies[SHARE_COOKIE]
private fun ApplicationCall.keepOutOfSearch() = response.header("X-Robots-Tag", "noindex")
