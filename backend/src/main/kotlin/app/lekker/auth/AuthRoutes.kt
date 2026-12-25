package app.lekker.auth

import app.lekker.core.AppConfig
import io.ktor.http.Cookie
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.authRoutes(config: AppConfig, auth: AuthService) {
    route("/api/auth") {
        get("/status") {
            call.respond(auth.status())
        }

        post("/register") {
            val (token, me) = auth.register(call.receive<RegisterRequest>())
            call.setSessionCookie(config, token)
            call.respond(HttpStatusCode.Created, me)
        }

        post("/login") {
            val (token, me) = auth.login(call.receive<LoginRequest>())
            call.setSessionCookie(config, token)
            call.respond(me)
        }

        post("/password") {
            call.setSessionCookie(config, auth.changePassword(call.user(), call.receive<ChangePasswordRequest>()))
            call.respond(HttpStatusCode.NoContent)
        }

        post("/logout") {
            call.request.cookies[SESSION_COOKIE]?.let { auth.logout(it) }
            call.response.cookies.append(sessionCookie(config, "", 0))
            // The photos the browser kept are this household's, and the next person to sign in here may not be in it.
            call.response.header("Clear-Site-Data", "\"cache\"")
            call.respond(HttpStatusCode.NoContent)
        }
    }

    get("/api/me") {
        call.respond(auth.me(call.user().id))
    }
}

private fun ApplicationCall.setSessionCookie(config: AppConfig, token: String) =
    response.cookies.append(sessionCookie(config, token, (SESSION_DAYS * 24 * 3600).toInt()))

private fun sessionCookie(config: AppConfig, value: String, maxAge: Int) = Cookie(
    name = SESSION_COOKIE,
    value = value,
    maxAge = maxAge,
    path = "/",
    httpOnly = true,
    secure = config.secureCookies,
    extensions = mapOf("SameSite" to "Lax"),
)
