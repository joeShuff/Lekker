package app.lekker.auth

import app.lekker.core.AppConfig
import app.lekker.core.db
import io.ktor.http.Cookie
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.authRoutes(config: AppConfig) {
    route("/api/auth") {
        get("/status") {
            call.respond(AuthStatus(db { registrationOpen(config.openRegistration) }))
        }

        post("/register") {
            val req = call.receive<RegisterRequest>()
            val (userId, token) = db {
                val id = registerUser(req, config.openRegistration)
                id to createSession(id)
            }
            call.setSessionCookie(config, token)
            call.respond(HttpStatusCode.Created, db { loadMe(userId) })
        }

        post("/login") {
            val req = call.receive<LoginRequest>()
            val (userId, token) = db {
                val id = checkLogin(req)
                id to createSession(id)
            }
            call.setSessionCookie(config, token)
            call.respond(db { loadMe(userId) })
        }

        post("/logout") {
            call.request.cookies[SESSION_COOKIE]?.let { token -> db { endSession(token) } }
            call.response.cookies.append(sessionCookie(config, "", 0))
            call.respond(HttpStatusCode.NoContent)
        }
    }

    get("/api/me") {
        val user = call.user()
        call.respond(db { loadMe(user.id) })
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
