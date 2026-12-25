package app.lekker.client.data

import app.lekker.auth.AuthStatus
import app.lekker.auth.MeResponse
import app.lekker.client.domain.LekkerException
import app.lekker.core.ChangeEvent
import app.lekker.core.ErrorResponse
import app.lekker.photos.PhotoDto
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.source
import io.github.vinceglb.filekit.startAccessingSecurityScopedResource
import io.github.vinceglb.filekit.stopAccessingSecurityScopedResource
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.plugins.sse.sse
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormBuilder
import io.ktor.client.request.forms.InputProvider
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.setCookie
import io.ktor.serialization.kotlinx.json.json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.serialization.json.Json

/** The same settings as the backend: it leaves nulls out, and may send fields this version doesn't know yet. */
internal val lekkerJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** A call that didn't work, with a message to show. [status] is null when the server couldn't be reached. */
class ApiException(message: String, val status: HttpStatusCode? = null) : LekkerException(message)

private const val SESSION_COOKIE = "lekker_session"

/**
 * The Lekker server's API. Screens use [get], [post], [put], [patch] and [delete], which add the server address and
 * the session, and throw an [ApiException] for anything that goes wrong.
 *
 * The session is the same cookie browsers get. It is kept and sent by hand, so the phone decides where it's stored.
 */
class LekkerApi(private val store: SessionStore, engine: HttpClientEngine) {
    internal val http = HttpClient(engine) {
        install(ContentNegotiation) { json(lekkerJson) }
        install(SSE)
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
    }

    /** Called when the server no longer accepts the session, for example after 90 days. */
    internal var onSessionEnded: () -> Unit = {}

    suspend inline fun <reified T> get(path: String): T = call(HttpMethod.Get, path).read()
    suspend inline fun <reified T, reified B : Any> post(path: String, body: B): T = call(HttpMethod.Post, path) { setBody(body) }.read()
    suspend inline fun <reified T, reified B : Any> put(path: String, body: B): T = call(HttpMethod.Put, path) { setBody(body) }.read()
    suspend inline fun <reified T, reified B : Any> patch(path: String, body: B): T = call(HttpMethod.Patch, path) { setBody(body) }.read()
    suspend fun delete(path: String) {
        call(HttpMethod.Delete, path)
    }

    /** Saves a photo on the server, to add to a recipe or a meal. */
    suspend fun uploadPhoto(image: ByteArray, type: ContentType): PhotoDto = form("/api/photos", 2.minutes) {
        append(
            "file",
            image,
            Headers.build {
                append(HttpHeaders.ContentType, type.toString())
                append(HttpHeaders.ContentDisposition, "filename=\"photo.${type.contentSubtype}\"")
            },
        )
    }.read()

    /** Sends a form, with any [files] read from the phone as they're sent, since they can be bigger than its memory. */
    suspend inline fun <reified T> postForm(path: String, values: Map<String, String>, files: Map<String, PlatformFile> = emptyMap()): T =
        sendForm(path, values, files).read()

    @PublishedApi
    internal suspend fun sendForm(path: String, values: Map<String, String>, files: Map<String, PlatformFile>): HttpResponse {
        // iOS only lets the app read a file from outside it between these two.
        files.values.forEach { it.startAccessingSecurityScopedResource() }
        try {
            return form(path, if (files.isEmpty()) 1.minutes else 1.hours) {
                values.forEach { (name, value) -> append(name, value) }
                files.forEach { (name, file) ->
                    val headers = Headers.build { append(HttpHeaders.ContentDisposition, "filename=\"upload\"") }
                    append(name, InputProvider(file.size()) { file.source().buffered() }, headers)
                }
            }
        } finally {
            files.values.forEach { it.stopAccessingSecurityScopedResource() }
        }
    }

    private suspend fun form(path: String, timeout: Duration, parts: FormBuilder.() -> Unit): HttpResponse = call(HttpMethod.Post, path) {
        headers.remove(HttpHeaders.ContentType) // The form sets its own.
        timeout { requestTimeoutMillis = timeout.inWholeMilliseconds }
        setBody(MultiPartFormDataContent(formData(parts)))
    }

    /** The address of a photo, and the header that lets us see it. */
    internal fun photo(id: Long, thumbnail: Boolean): Pair<String, String> =
        "${server()}/api/photos/$id${if (thumbnail) "?size=thumb" else ""}" to "$SESSION_COOKIE=${store.token}"

    /**
     * Checks there is a Lekker server at [address] and returns the address to use from now on. That differs when the
     * server redirects, usually from http to https: a redirected sign-in would lose what was sent.
     */
    suspend fun findServer(address: String): String {
        val path = "/api/auth/status"
        val response = reaching(address) { http.get(address + path) }
        val found = response.request.url.toString()
        val isLekker = response.status.isSuccess() && found.endsWith(path) && try {
            response.body<AuthStatus>()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false // Some other website answered.
        }
        if (!isLekker) throw ApiException("There's no Lekker server at $address")
        return found.removeSuffix(path)
    }

    /** Signs in or up at [path]. Returns the session token from the response's cookie, and who it is for. */
    internal suspend inline fun <reified B : Any> startSession(path: String, body: B): Pair<String, MeResponse> {
        val response = call(HttpMethod.Post, path) { setBody(body) }
        val cookie = response.setCookie().firstOrNull { it.name == SESSION_COOKIE }
            ?: throw ApiException("The server didn't start a session. Is something in front of it removing cookies?")
        // As a browser would: the server says when its session may only travel over https.
        if (cookie.secure && response.request.url.protocol != URLProtocol.HTTPS) {
            throw ApiException("This server only signs in over https. Use its https address")
        }
        return cookie.value to response.read()
    }

    /** Listens to the household's changes until the connection ends. Always ends by throwing an [ApiException]. */
    internal suspend fun listen(onConnected: suspend () -> Unit, onChange: suspend (ChangeEvent) -> Unit): Nothing {
        val server = server()
        val token = store.token
        try {
            reaching(server) {
                http.sse("$server/api/events", request = {
                    session(token)
                    // The server sends something every 25 seconds, so a longer silence is a dead connection.
                    timeout { socketTimeoutMillis = 60_000 }
                }) {
                    onConnected()
                    incoming.collect { event ->
                        if (event.event == "change") event.data?.let { onChange(lekkerJson.decodeFromString(it)) }
                    }
                }
            }
        } catch (e: SSEClientException) {
            endSessionIf(e.response?.status, token)
            throw ApiException("Live updates stopped", e.response?.status)
        }
        throw ApiException("Live updates stopped")
    }

    @PublishedApi
    internal suspend fun call(method: HttpMethod, path: String, configure: HttpRequestBuilder.() -> Unit = {}): HttpResponse {
        val server = server()
        val token = store.token
        val response = reaching(server) {
            http.request(server + path) {
                this.method = method
                session(token)
                contentType(ContentType.Application.Json)
                configure()
            }
        }
        if (response.status.isSuccess()) return response
        endSessionIf(response.status, token)
        val message = try {
            response.body<ErrorResponse>().error
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "Something went wrong (${response.status.value})" // Not from Lekker: likely the proxy in front of it.
        }
        throw ApiException(message, response.status)
    }

    /** The answer's body. A 200 can still be the wrong thing: a proxy's sign-in page, or a much newer server. */
    @PublishedApi
    internal suspend inline fun <reified T> HttpResponse.read(): T = try {
        body()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        throw ApiException("Couldn't read the server's answer. Is the app up to date?", status)
    }

    private fun server() = store.server ?: throw ApiException("Choose a Lekker server first")

    private fun HttpRequestBuilder.session(token: String?) {
        if (token != null) header(HttpHeaders.Cookie, "$SESSION_COOKIE=$token")
    }

    /** Only for the session still in use: a slow answer to an old one mustn't sign out whoever signed in since. */
    private fun endSessionIf(status: HttpStatusCode?, token: String?) {
        if (status == HttpStatusCode.Unauthorized && token != null && token == store.token) onSessionEnded()
    }

    private inline fun <T> reaching(server: String, block: () -> T): T = try {
        block()
    } catch (_: IOException) {
        throw ApiException("Can't reach $server. Check the address and your connection.")
    }
}
