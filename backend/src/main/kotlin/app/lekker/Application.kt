package app.lekker

import app.lekker.auth.apiTokenRoutes
import app.lekker.auth.authRoutes
import app.lekker.auth.ctx
import app.lekker.auth.stillIn
import app.lekker.backup.MAX_BACKUP_BYTES
import app.lekker.backup.backupRoutes
import app.lekker.cards.cardRoutes
import app.lekker.core.ApiError
import app.lekker.core.AppConfig
import app.lekker.core.Db
import app.lekker.core.ErrorResponse
import app.lekker.core.EventBus
import app.lekker.core.LEKKER_VERSION
import app.lekker.core.forbidden
import app.lekker.history.historyRoutes
import app.lekker.household.householdRoutes
import app.lekker.household.memberRoutes
import app.lekker.imports.MAX_IMPORT_BYTES
import app.lekker.imports.importRoutes
import app.lekker.ingredients.categoryRoutes
import app.lekker.ingredients.ingredientMergeRoutes
import app.lekker.ingredients.ingredientRoutes
import app.lekker.mcp.mcpRoutes
import app.lekker.photos.MAX_PHOTO_BYTES
import app.lekker.photos.photoRoutes
import app.lekker.rebuy.rebuyRoutes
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
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.CompressedFileType
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.calllogging.processingTimeMillis
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.CompressionConfig
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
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

fun Application.lekker(config: AppConfig, events: EventBus = EventBus(), eventsPingMillis: Long = 25_000) {
    val log = LoggerFactory.getLogger("lekker")
    log.info("Lekker $LEKKER_VERSION")
    Db.init(config)

    install(ContentNegotiation) { json(json) }
    // Only answers: unpacking requests would let a small one grow without limit.
    install(Compression) { mode = CompressionConfig.Mode.CompressResponse }
    install(RequestBodyLimit) { bodyLimit { maxBody(it.request.path()) } }
    install(SSE)
    install(CallLogging) {
        level = Level.INFO
        filter { it.request.path().startsWith("/api") && it.request.path() != "/api/events" }
        format { "${it.response.status()}: ${it.request.httpMethod.value} - ${loggedPath(it.request.path())} in ${it.processingTimeMillis()}ms" }
    }
    install(StatusPages) {
        exception<ApiError> { call, e -> call.respond(e.status, ErrorResponse(e.message ?: "Error")) }
        exception<PayloadTooLargeException> { call, _ -> call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("That's too big")) }
        exception<BadRequestException> { call, e ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.cause?.message ?: e.message ?: "Bad request"))
        }
        exception<Throwable> { call, e ->
            log.error("Unhandled error on ${loggedPath(call.request.path())}", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Something went wrong"))
        }
    }

    val services = Services(config, events)
    refuseOtherSites()
    queuedChanges(services.sync)
    launch { services.backups.keepOnSchedule() }
    routing {
        get("/api/health") { call.respond(mapOf("status" to "ok", "version" to LEKKER_VERSION)) }
        authRoutes(config, services.auth)
        householdRoutes(services.households)
        memberRoutes(services.households)
        recipeShareRoutes(config, services.recipes, services.photos)
        eventRoutes(events, eventsPingMillis)
        featureRoutes(services)

        route("/api/{...}") {
            handle { call.respond(HttpStatusCode.NotFound, ErrorResponse("Not found")) }
        }
        // The built React app, with index.html as the fallback for client-side routes.
        staticResources("/", "static") {
            default("index.html")
            // The Dockerfile makes these. Without one, a file is compressed again each time it's asked for.
            preCompressed(CompressedFileType.GZIP)
        }
    }
}

/**
 * Refuses changes that another website asks someone's browser to make with their session. The cookie isn't sent for
 * most sites, but is for one next door, such as another app on the same domain. Browsers say where a request came
 * from; apps and assistants don't send this, and an API key can't be used without being known.
 */
private fun Application.refuseOtherSites() = intercept(ApplicationCallPipeline.Plugins) {
    val from = call.request.headers["Sec-Fetch-Site"]
    val changes = call.request.httpMethod !in setOf(HttpMethod.Get, HttpMethod.Head, HttpMethod.Options)
    if (changes && (from == "same-site" || from == "cross-site") && call.request.headers["Authorization"] == null) {
        forbidden("Open Lekker itself to do that")
    }
}

/** The most a request can send. Photos and import files are the only big things. */
private fun maxBody(path: String): Long = when {
    path == "/api/photos" || path == "/api/loyalty-cards/scan" -> MAX_PHOTO_BYTES + MEGABYTE
    path.startsWith("/api/import/") && !path.startsWith("/api/import/runs/") && !path.endsWith("/connect") -> MAX_IMPORT_BYTES + MEGABYTE
    path == "/api/backups/restore" -> MAX_BACKUP_BYTES + MEGABYTE
    else -> 2 * MEGABYTE
}

private const val MEGABYTE = 1024L * 1024

/** The path without a recipe link's token, which would let anyone who can read the log open the recipe. */
internal fun loggedPath(path: String) = path.replace(sharedToken, "/api/shared/***")
private val sharedToken = Regex("^/api/shared/[^/]+")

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
    rebuyRoutes(services.rebuy)
    storageRoutes(services.stock)
    stockRoutes(services.stock)
    mealPlanRoutes(services.plan)
    useSoonRoutes(services.useSoon)
    cardRoutes(services.cards)
    backupRoutes(services.backups)
    historyRoutes(services.history)
    apiTokenRoutes(services.auth)
    mcpRoutes(services)
}

/** Changes as they happen. Every [pingMillis] it says it's still there, and checks that it should be. */
fun Route.eventRoutes(events: EventBus, pingMillis: Long) {
    sse("/api/events") {
        val ctx = call.ctx()
        val changes = launch {
            events.subscribe(ctx.householdId).collect { event ->
                send(ServerSentEvent(data = json.encodeToString(event), event = "change"))
            }
        }
        try {
            // Ends once they've signed out, been taken out of the household or had their key removed.
            while (call.stillIn(ctx.householdId)) {
                send(ServerSentEvent(comments = "ping"))
                delay(pingMillis)
            }
        } finally {
            changes.cancel()
        }
    }
}
