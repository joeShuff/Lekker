package app.lekker.menus

import app.lekker.auth.ctx
import app.lekker.core.longParam
import app.lekker.plan.ids
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** Saved menus: sets of recipes to plan and shop for together. */
fun Route.menuRoutes(menus: MenuService) {
    get("/api/menus") {
        call.respond(menus.list(call.ctx()))
    }

    post("/api/menus") {
        val ctx = call.ctx()
        call.respond(HttpStatusCode.Created, menus.create(ctx, call.receive<MenuInput>()))
    }

    put("/api/menus/{id}") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(menus.update(ctx, id, call.receive<MenuInput>()))
    }

    delete("/api/menus/{id}") {
        menus.delete(call.ctx(), call.longParam())
        call.respond(HttpStatusCode.NoContent)
    }

    get("/api/menus/{id}/ingredients") {
        call.respond(menus.ingredients(call.ctx(), call.longParam(), call.ids("make").orEmpty()))
    }

    post("/api/menus/{id}/plan") {
        val ctx = call.ctx()
        val id = call.longParam()
        call.respond(HttpStatusCode.Created, menus.plan(ctx, id, call.receive<PlanMenuInput>()))
    }
}
