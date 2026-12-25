package app.lekker

import app.lekker.auth.apiTokenRoutes
import app.lekker.auth.authRoutes
import app.lekker.auth.ctx
import app.lekker.cards.cardRoutes
import app.lekker.core.ApiError
import app.lekker.core.AppConfig
import app.lekker.core.Db
import app.lekker.core.ErrorResponse
import app.lekker.core.EventBus
import app.lekker.core.LEKKER_VERSION
import app.lekker.household.householdRoutes
import app.lekker.household.memberRoutes
import app.lekker.imports.importRoutes
import app.lekker.ingredients.categoryRoutes
import app.lekker.ingredients.ingredientMergeRoutes
import app.lekker.ingredients.ingredientRoutes
import app.lekker.mcp.mcpRoutes
import app.lekker.menus.menuRoutes
import app.lekker.photos.photoRoutes
import app.lekker.recipes.recipeRoutes
import app.lekker.recipes.recipeShareRoutes
import app.lekker.shopping.shopRoutes
import app.lekker.shopping.shoppingItemRoutes
import app.lekker.shopping.shoppingListRoutes
import app.lekker.stock.stockRoutes
import app.lekker.plan.mealPlanRoutes
import app.lekker.stock.storageRoutes
import app.lekker.sync.queuedChanges
import app.lekker.units.unitRoutes
import app.lekker.usesoon.useSoonRoutes
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import org.slf4j.event.Level

val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

fun main() {
    val config = AppConfig.fromEnv()
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        lekker(config)
    }.start(wait = true)
}

fun Application.lekker(config: AppConfig, events: EventBus = EventBus()) {
    val log = LoggerFactory.getLogger("lekker")
    log.info("Lekker $LEKKER_VERSION")
    Db.init(config)

    install(ContentNegotiation) { json(json) }
    install(Compression)
    install(SSE)
    install(CallLogging) {
        level = Level.INFO
        filter { it.request.path().startsWith("/api") && it.request.path() != "/api/events" }
    }
    install(StatusPages) {
        exception<ApiError> { call, e -> call.respond(e.status, ErrorResponse(e.message ?: "Error")) }
        exception<BadRequestException> { call, e ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.cause?.message ?: e.message ?: "Bad request"))
        }
        exception<Throwable> { call, e ->
            log.error("Unhandled error on ${call.request.path()}", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Something went wrong"))
        }
    }

    val services = Services(config, events)
    queuedChanges(services.sync)
    routing {
        get("/api/health") { call.respond(mapOf("status" to "ok", "version" to LEKKER_VERSION)) }
        authRoutes(config, services.auth)
        householdRoutes(services.households)
        memberRoutes(services.households)
        recipeShareRoutes(config, services.recipes, services.photos)
        eventRoutes(events)
        featureRoutes(services)

        route("/api/{...}") {
            handle { call.respond(HttpStatusCode.NotFound, ErrorResponse("Not found")) }
        }
        // The built React app, with index.html as the fallback for client-side routes.
        staticResources("/", "static") {
            default("index.html")
        }
    }
}

/** Feature modules hook their routes in here. */
fun Route.featureRoutes(services: Services) {
    unitRoutes(services.ingredients)
    ingredientRoutes(services.ingredients)
    categoryRoutes(services.ingredients)
    ingredientMergeRoutes(services.ingredients)
    photoRoutes(services.photos)
    recipeRoutes(services.recipes)
    importRoutes(services.imports)
    shopRoutes(services.shopping)
    shoppingListRoutes(services.shopping)
    shoppingItemRoutes(services.shopping)
    storageRoutes(services.stock)
    stockRoutes(services.stock)
    mealPlanRoutes(services.plan)
    menuRoutes(services.menus)
    useSoonRoutes(services.useSoon)
    cardRoutes(services.cards)
    apiTokenRoutes(services.auth)
    mcpRoutes(services)
}

fun Route.eventRoutes(events: EventBus) {
    sse("/api/events") {
        val ctx = call.ctx()
        val heartbeat = launch {
            while (true) {
                send(ServerSentEvent(comments = "ping"))
                delay(25_000)
            }
        }
        try {
            events.subscribe(ctx.householdId).collect { event ->
                send(ServerSentEvent(data = json.encodeToString(event), event = "change"))
            }
        } finally {
            heartbeat.cancel()
        }
    }
}
