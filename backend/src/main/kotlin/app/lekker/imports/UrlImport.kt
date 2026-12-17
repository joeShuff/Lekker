package app.lekker.imports

import app.lekker.core.badRequest
import app.lekker.recipes.RecipeIngredientInput
import app.lekker.recipes.RecipeInput
import app.lekker.recipes.RecipeStepInput
import app.lekker.units.IngredientLineParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** A recipe read from a web page, plus the URL of its main image. */
data class ScrapedRecipe(val input: RecipeInput, val imageUrl: String?)

object UrlImport {
    private val client = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10))
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val UA = "Mozilla/5.0 (compatible; Lekker recipe import)"

    /** Only fetch public http(s) addresses, so recipe import can't be used to poke at the home network. */
    fun checkUrl(url: String): URI {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: badRequest("That isn't a link")
        if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) badRequest("Use an http or https link")
        val addresses = runCatching { InetAddress.getAllByName(uri.host).toList() }.getOrNull() ?: badRequest("Couldn't find ${uri.host}")
        if (addresses.any { it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress || it.isAnyLocalAddress || it.isMulticastAddress }) {
            badRequest("Lekker only imports from public websites")
        }
        return uri
    }

    fun fetch(uri: URI, maxBytes: Int = 5 * 1024 * 1024): Pair<ByteArray, String?> {
        val req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,image/*;q=0.9,*/*;q=0.8").GET().build()
        val res = runCatching { client.send(req, HttpResponse.BodyHandlers.ofInputStream()) }
            .getOrElse { badRequest("Couldn't load that page: ${it.message}") }
        if (res.statusCode() !in 200..299) badRequest("That page answered ${res.statusCode()}")
        val bytes = res.body().use { it.readNBytes(maxBytes) }
        return bytes to res.headers().firstValue("content-type").orElse(null)
    }

    fun scrape(url: String): ScrapedRecipe {
        val uri = checkUrl(url)
        val (bytes, _) = fetch(uri)
        return parse(bytes.decodeToString(), uri.toString())
    }

    /** Reads the schema.org Recipe that nearly every recipe site embeds as JSON-LD. */
    fun parse(html: String, url: String): ScrapedRecipe {
        val doc = Jsoup.parse(html, url)
        val recipe = doc.select("script[type=application/ld+json]")
            .mapNotNull { runCatching { json.parseToJsonElement(it.data()) }.getOrNull() }
            .firstNotNullOfOrNull { findRecipe(it) }
            ?: badRequest("Couldn't find a recipe on that page")

        val name = text(recipe["name"]) ?: doc.title().ifBlank { null } ?: badRequest("The recipe has no name")
        val ingredients = list(recipe["recipeIngredient"] ?: recipe["ingredients"]).map { line ->
            val p = IngredientLineParser.parse(clean(line))
            RecipeIngredientInput(name = p.name.take(200), amount = p.amount, unit = p.unit, note = p.note)
        }.filter { !it.name.isNullOrBlank() }
        val steps = instructions(recipe["recipeInstructions"]).map { RecipeStepInput(text = it) }
        val tags = (keywords(recipe["keywords"]) + list(recipe["recipeCategory"]) + list(recipe["recipeCuisine"]))
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() && it.length < 40 }.distinct().take(12)
        val input = RecipeInput(
            name = clean(name).take(200),
            description = text(recipe["description"])?.let(::clean)?.take(1000),
            servings = servings(recipe["recipeYield"]) ?: 4,
            prepMinutes = minutes(text(recipe["prepTime"])),
            cookMinutes = minutes(text(recipe["cookTime"])) ?: minutes(text(recipe["totalTime"]))
                ?.minus(minutes(text(recipe["prepTime"])) ?: 0)?.takeIf { it > 0 },
            sourceUrl = url,
            tags = tags,
            ingredients = ingredients,
            steps = steps,
        )
        return ScrapedRecipe(input, image(recipe["image"])?.let { runCatching { URI(url).resolve(it).toString() }.getOrNull() })
    }

    private fun isRecipe(o: JsonObject): Boolean = when (val t = o["@type"]) {
        is JsonPrimitive -> t.contentOrNull.equals("Recipe", ignoreCase = true)
        is JsonArray -> t.any { (it as? JsonPrimitive)?.contentOrNull.equals("Recipe", ignoreCase = true) }
        else -> false
    }

    private fun findRecipe(e: JsonElement): JsonObject? = when (e) {
        is JsonObject -> if (isRecipe(e)) e else (e["@graph"] ?: e["mainEntity"])?.let { findRecipe(it) }
        is JsonArray -> e.firstNotNullOfOrNull { findRecipe(it) }
        else -> null
    }

    private fun text(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> e.contentOrNull?.trim()?.ifEmpty { null }
        is JsonArray -> e.firstNotNullOfOrNull { text(it) }
        is JsonObject -> text(e["text"] ?: e["name"] ?: e["@value"])
        else -> null
    }

    private fun list(e: JsonElement?): List<String> = when (e) {
        is JsonArray -> e.mapNotNull { text(it) }
        null -> emptyList()
        else -> listOfNotNull(text(e))
    }

    private fun keywords(e: JsonElement?): List<String> = list(e).flatMap { it.split(',') }

    private fun instructions(e: JsonElement?): List<String> = when (e) {
        null -> emptyList()
        is JsonPrimitive -> (e.contentOrNull ?: "").split(Regex("\n+")).map(::clean).filter { it.isNotBlank() }
        is JsonArray -> e.flatMap { instructions(it) }
        is JsonObject -> when {
            e["itemListElement"] != null -> {
                val heading = text(e["name"])?.let { "**${clean(it)}**" }
                val inner = instructions(e["itemListElement"])
                if (heading != null && inner.isNotEmpty()) listOf(heading + "\n" + inner.first()) + inner.drop(1) else inner
            }
            else -> listOfNotNull(text(e["text"] ?: e["name"])?.let(::clean))
        }
    }

    private fun image(e: JsonElement?): String? = when (e) {
        is JsonPrimitive -> e.contentOrNull
        is JsonArray -> e.firstNotNullOfOrNull { image(it) }
        is JsonObject -> image(e["url"] ?: e["contentUrl"])
        else -> null
    }

    private fun servings(e: JsonElement?): Int? =
        list(e).firstNotNullOfOrNull { Regex("\\d+").find(it)?.value?.toIntOrNull() }?.takeIf { it in 1..1000 }

    /** ISO 8601 durations like PT1H15M. */
    fun minutes(iso: String?): Int? {
        if (iso == null) return null
        val m = Regex("""P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:\d+S)?)?""", RegexOption.IGNORE_CASE).matchEntire(iso.trim()) ?: return null
        val (d, h, min) = m.destructured
        val total = (d.toIntOrNull() ?: 0) * 1440 + (h.toIntOrNull() ?: 0) * 60 + (min.toIntOrNull() ?: 0)
        return total.takeIf { it > 0 }
    }

    private fun clean(s: String) = Parser.unescapeEntities(Jsoup.parse(s).text(), false).replace(Regex("\\s+"), " ").trim()
}
