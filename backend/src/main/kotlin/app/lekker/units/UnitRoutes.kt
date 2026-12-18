package app.lekker.units

import app.lekker.auth.ctx
import app.lekker.ingredients.IngredientService
import app.lekker.ingredients.ParseRequest
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** The unit table, and reading written ingredient lines into amount, unit and name. */
fun Route.unitRoutes(ingredients: IngredientService) {
    get("/api/units") { call.respond<List<UnitDef>>(Units.all) }

    post("/api/parse-ingredients") {
        val ctx = call.ctx()
        call.respond(ingredients.parseLines(ctx, call.receive<ParseRequest>().lines))
    }
}
