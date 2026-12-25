package app.lekker.imports.providers.tandoor

import app.lekker.imports.ImportProblem
import app.lekker.imports.PhotoData
import app.lekker.imports.readAnswer
import java.net.InetAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Reads Tandoor's REST API with an API key. Tandoor usually lives on the home network, so unlike
 * website imports this reaches private addresses, but only the one host the user typed: links to
 * anywhere else (a next page, a redirect, a photo) are refused or moved onto that host.
 */
class TandoorClient(url: String, private val token: String) {
    private val base: URI = runCatching { URI(url.trim().trimEnd('/') + "/") }.getOrNull()
        ?.takeIf { it.scheme in setOf("http", "https") && !it.host.isNullOrBlank() }
        ?: throw ImportProblem("The Tandoor URL must be an http or https link")

    init {
        // Never where cloud servers keep their own credentials (169.254.169.254).
        if (runCatching { InetAddress.getAllByName(base.host) }.getOrNull().orEmpty().any { it.isLinkLocalAddress }) {
            throw ImportProblem("Tandoor can't be at that address")
        }
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** GETs an API path, such as "api/meal-type/", with [query] parameters. */
    fun get(path: String, query: Map<String, String> = emptyMap()): JsonElement = getUri(resolve(path, query))

    /**
     * Every item of a list endpoint. Handles Tandoor's paged answers (`results` and a `next`
     * link) as well as plain lists.
     */
    fun all(path: String, query: Map<String, String> = emptyMap(), onPage: (done: Int, total: Int?) -> Unit = { _, _ -> }): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var next: URI? = resolve(path, query)
        var pages = 0
        while (next != null && pages++ < 1000 && out.size < MAX_ITEMS) {
            when (val page = getUri(next)) {
                is JsonArray -> { out += page.mapNotNull { it as? JsonObject }; next = null }
                is JsonObject -> {
                    out += (page["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                    onPage(out.size, (page["count"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull())
                    next = (page["next"] as? JsonPrimitive)?.contentOrNull?.let { onHost(it) }
                }
                else -> next = null
            }
        }
        return out
    }

    /** A recipe photo. Tandoor behind a proxy links photos by its public address, so they're fetched from the typed host. */
    fun photo(link: String): PhotoData? = runCatching {
        val res = send(onHost(link), "image/*")
        if (res.statusCode() !in 200..299) return null
        val bytes = res.body().use { it.readAnswer(MAX_IMAGE) }
        PhotoData(bytes, res.headers().firstValue("content-type").orElse(null))
    }.getOrNull()

    /** [link] moved onto the host the user typed, keeping its path and query. */
    private fun onHost(link: String): URI {
        val u = base.resolve(link.trim())
        return URI("${base.scheme}://${base.rawAuthority}${u.rawPath}" + (u.rawQuery?.let { "?$it" } ?: ""))
    }

    private fun resolve(path: String, query: Map<String, String>): URI {
        val q = query.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        return base.resolve(path.trimStart('/') + if (q.isEmpty()) "" else "?$q")
    }

    private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

    private fun getUri(uri: URI): JsonElement {
        val res = send(uri, "application/json")
        val body = res.body().use { it.readAnswer(MAX_ANSWER).decodeToString() }
        when (res.statusCode()) {
            in 200..299 -> {}
            in 300..399 -> throw ImportProblem(
                "Tandoor sent Lekker on to ${res.headers().firstValue("location").orElse("another address")}. Use that address instead.",
            )
            401, 403 -> throw ImportProblem("Tandoor refused that API key. Check it has read access.")
            404 -> throw ImportProblem("Tandoor answered 404 for ${uri.path}. Is that the address of your Tandoor?")
            else -> throw ImportProblem("Tandoor answered ${res.statusCode()} for ${uri.path}")
        }
        return runCatching { json.parseToJsonElement(body) }.getOrElse {
            throw ImportProblem("That address didn't answer like Tandoor. Is it the address you open Tandoor at?")
        }
    }

    private fun send(uri: URI, accept: String): HttpResponse<java.io.InputStream> {
        val req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
            .header("Authorization", "Bearer $token")
            .header("Accept", accept)
            .GET().build()
        return try {
            client.send(req, HttpResponse.BodyHandlers.ofInputStream())
        } catch (e: java.io.IOException) {
            throw ImportProblem("Couldn't reach Tandoor at ${base.scheme}://${base.rawAuthority}: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val MAX_ANSWER = 20 * 1024 * 1024
        private const val MAX_IMAGE = 15 * 1024 * 1024
        private const val MAX_ITEMS = 100_000

        // No redirects: they could lead off the typed host.
        private val client: HttpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build()
    }
}
