package app.lekker.history

import app.lekker.auth.ctx
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/** Everything that happened in the household lately. */
fun Route.historyRoutes(history: HistoryService) {
    get("/api/household/history") {
        call.respond(history.recent(call.ctx()))
    }
}
