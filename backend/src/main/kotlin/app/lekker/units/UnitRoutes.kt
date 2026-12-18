package app.lekker.units

import app.lekker.auth.ctx
import app.lekker.core.db
import app.lekker.ingredients.ParseRequest
import app.lekker.ingredients.ParsedLineDto
import app.lekker.ingredients.findIngredientByName
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** The unit table, and reading written ingredient lines into amount, unit and name. */
fun Route.unitRoutes() {
    get("/api/units") { call.respond<List<UnitDef>>(Units.all) }

    post("/api/parse-ingredients") {
        val ctx = call.ctx()
        val lines = call.receive<ParseRequest>().lines.filter { it.isNotBlank() }.map(IngredientLineParser::parse)
        call.respond(db {
            lines.map { p -> ParsedLineDto(p.amount, p.unit, p.name, p.note, findIngredientByName(ctx.householdId, p.name)) }
        })
    }
}
