package app.lekker.imports.providers.bring

import app.lekker.imports.ImportProblem
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Serializable
data class BringList(val listUuid: String, val name: String)

/** Something on a list. [itemId] is Bring's own (Swiss German) name for things in its catalogue, or what the user typed. */
@Serializable
data class BringItem(val itemId: String, val specification: String = "", val attributes: List<BringAttribute> = emptyList())

@Serializable
data class BringAttribute(val content: BringAttributeContent = BringAttributeContent())

@Serializable
data class BringAttributeContent(val urgent: Boolean? = null)

/** Several items one person added, changed or ticked off together. */
@Serializable
data class BringActivity(val type: String, val content: BringActivityContent)

@Serializable
data class BringActivityContent(val sessionDate: String, val publicUserUuid: String? = null, val items: List<BringItem> = emptyList())

@Serializable
data class BringTimeline(val timeline: List<BringActivity> = emptyList(), val totalEvents: Int = 0)

/** What's on a list: still to buy, and bought lately. */
@Serializable
data class BringItems(val purchase: List<BringItem> = emptyList(), val recently: List<BringItem> = emptyList())

/** The last thing that happened to an item. [action] is RECENTLY when it was ticked off, PURCHASE when it was put on the list. */
@Serializable
data class BringLastChange(val action: String, val dateTimeUtc: String, val publicUserUuid: String? = null)

/** When Bring thinks an item was last bought, which it uses to guess when it runs out. */
@Serializable
data class BringPrediction(val itemId: String, val lastPurchase: String? = null)

@Serializable
data class BringUser(val publicUuid: String, val name: String? = null, val email: String? = null)

/**
 * Reads a Bring account, signing in with its email and password. Bring has no public API: this
 * uses the one its own apps do, as worked out by the bring-api project that Home Assistant uses
 * (github.com/miaucl/bring-api), and in Bring's Android app for the statistics. It only ever reads.
 */
class BringClient(email: String, password: String) {
    private val auth: Auth = decode(Auth.serializer(), send(
        HttpRequest.newBuilder(URI("${apiUrl}v2/bringauth"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("email=${enc(email)}&password=${enc(password)}")),
        refused = "Bring refused that email and password. If you sign in to Bring with Google or Apple, set a password in Bring first.",
    ))

    fun lists(): List<BringList> = get(Lists.serializer(), "bringusers/${enc(auth.uuid)}/lists").lists

    fun items(listId: String): BringItems = get(ListContents.serializer(), "v2/bringlists/${enc(listId)}").items

    /** What people did to a list, as far back as Bring still says. */
    fun activity(listId: String): BringTimeline = get(BringTimeline.serializer(), "v2/bringlists/${enc(listId)}/activity")

    /** The last thing that happened to an item, or null when Bring doesn't know. */
    fun lastChange(listId: String, itemId: String): BringLastChange? =
        getOrNull(BringLastChange.serializer(), "v2/bringstatistics/history/list/${enc(listId)}/${enc(itemId)}")

    /** When Bring thinks things on a list were last bought. Only has things bought often enough to see a pattern. */
    fun predictions(listId: String): List<BringPrediction> =
        getOrNull(Predictions.serializer(), "v2/bringstatistics/cycletime/${enc(listId)}?listArticleLanguage=${locale(listId)}")?.predictions.orEmpty()

    fun members(listId: String): List<BringUser> = get(ListUsers.serializer(), "v2/bringlists/${enc(listId)}/users").users

    /** What Bring's catalogue names are in the language of a list, by [BringItem.itemId]. Empty when they're already in it. */
    fun names(listId: String): Map<String, String> {
        val locale = locale(listId)
        if (locale == CATALOGUE_LOCALE) return emptyMap()
        return names.getOrPut(locale) {
            val req = HttpRequest.newBuilder(URI("${webUrl}locale/articles.$locale.json")).GET()
            val catalogue = decode(MapSerializer(String.serializer(), String.serializer()), send(req))
            if (locale.startsWith("en-")) UNTRANSLATED + catalogue else catalogue
        }
    }

    private val names = mutableMapOf<String, Map<String, String>>()
    private val settings by lazy { get(Settings.serializer(), "bringusersettings/${enc(auth.uuid)}") }
    private val accountLocale by lazy { localeOf(get(Account.serializer(), "v2/bringusers/${enc(auth.uuid)}").userLocale) }

    /** The language a list is in: its own when it has one, or else the account's. */
    private fun locale(listId: String): String = settings.userlistsettings.firstOrNull { it.listUuid == listId }
        ?.usersettings?.firstOrNull { it.key == "listArticleLanguage" }?.value?.takeIf { it in LOCALES } ?: accountLocale

    /** Null when Bring has nothing there. */
    private fun <T> getOrNull(type: kotlinx.serialization.KSerializer<T>, path: String): T? =
        try { get(type, path) } catch (e: NothingThere) { null }

    private fun <T> get(type: kotlinx.serialization.KSerializer<T>, path: String): T = decode(type, send(
        HttpRequest.newBuilder(URI(apiUrl + path))
            .header("Authorization", "${auth.token_type} ${auth.access_token}")
            .header("X-BRING-USER-UUID", auth.uuid)
            .header("X-BRING-PUBLIC-USER-UUID", auth.publicUuid)
            .GET(),
    ))

    private fun send(req: HttpRequest.Builder, refused: String = "Bring didn't let Lekker read that. Try again."): String {
        val res = try {
            http.send(
                req.timeout(Duration.ofSeconds(30))
                    // The key every copy of Bring's Android app sends. It isn't a secret and isn't anyone's own.
                    .header("X-BRING-API-KEY", "cof4Nc6D8saplXjE3h3HXqHH8m7VU2i1Gs0g85Sp")
                    .header("X-BRING-CLIENT", "android")
                    .header("X-BRING-APPLICATION", "bring")
                    .header("X-BRING-COUNTRY", "GB")
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )
        } catch (e: java.io.IOException) {
            throw ImportProblem("Couldn't reach Bring: ${e.message ?: e.javaClass.simpleName}")
        }
        return when (res.statusCode()) {
            in 200..299 -> res.body()
            // It answers 400 rather than 401 when the email isn't one it knows.
            400, 401, 403 -> throw ImportProblem(refused)
            404 -> throw NothingThere()
            429 -> throw ImportProblem("Bring says Lekker has asked too often. Try again in a while.")
            else -> throw ImportProblem("Bring answered ${res.statusCode()}. Try again later.")
        }
    }

    private fun <T> decode(type: kotlinx.serialization.KSerializer<T>, body: String): T = runCatching { json.decodeFromString(type, body) }.getOrElse {
        throw ImportProblem("Bring's answer wasn't what Lekker expected. It may have changed how it works.")
    }

    private class NothingThere : ImportProblem("Bring answered 404. It may have changed how it works.")

    @Suppress("PropertyName")
    @Serializable
    private data class Auth(val uuid: String, val publicUuid: String, val access_token: String, val token_type: String = "Bearer")

    @Serializable
    private data class Lists(val lists: List<BringList>)

    @Serializable
    private data class ListContents(val items: BringItems)

    @Serializable
    private data class Predictions(val predictions: List<BringPrediction> = emptyList())

    @Serializable
    private data class ListUsers(val users: List<BringUser> = emptyList())

    @Serializable
    private data class Setting(val key: String, val value: String)

    @Serializable
    private data class ListSettings(val listUuid: String, val usersettings: List<Setting> = emptyList())

    @Serializable
    private data class Settings(val userlistsettings: List<ListSettings> = emptyList())

    @Serializable
    private data class Account(val userLocale: Locale)

    @Serializable
    data class Locale(val language: String, val country: String)

    companion object {
        /** Where Bring is. Only tests change these. */
        internal var apiUrl = "https://api.getbring.com/rest/"
        internal var webUrl = "https://web.getbring.com/"

        /** The language [BringItem.itemId]s are in. */
        private const val CATALOGUE_LOCALE = "de-CH"
        private val LOCALES = setOf(
            "de-AT", "de-CH", "de-DE", "en-AU", "en-CA", "en-GB", "en-US", "es-ES", "fr-CH", "fr-FR", "hu-HU",
            "it-CH", "it-IT", "nb-NO", "nl-NL", "pl-PL", "pt-BR", "ru-RU", "sv-SE", "tr-TR",
        )

        /** Things Bring's English catalogues leave out, so they'd come across in German. */
        private val UNTRANSLATED = mapOf(
            "Pastinaken" to "Parsnips", "Rosenkohl" to "Brussels sprouts", "Champignons" to "Mushrooms",
            "Essiggurken" to "Gherkins", "Geschirrglanz" to "Rinse aid", "Kaki" to "Persimmon",
            "Kräuterbutter" to "Herb butter", "Mandelmus" to "Almond butter", "Salzstangen" to "Pretzel sticks",
            "Silberzwiebeln" to "Pickled onions", "Sirup" to "Syrup", "Spülmittel" to "Washing up liquid",
            "Streichhölzer" to "Matches", "Strohhalme" to "Straws", "Thon" to "Tuna", "Torte" to "Cake",
            "Wildreis" to "Wild rice", "Zahnstocher" to "Toothpicks", "Zigarren" to "Cigars", "Zwetschgen" to "Plums",
        )

        /** The catalogue for someone's language and country, or for their language elsewhere. */
        internal fun localeOf(l: Locale): String = "${l.language}-${l.country}".takeIf { it in LOCALES }
            ?: if (l.language == "de") "de-DE" else LOCALES.filter { it.startsWith("${l.language}-") }.let { found ->
                found.firstOrNull { it.endsWith(l.language.uppercase()) } ?: found.firstOrNull() ?: "en-GB"
            }

        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8).replace("+", "%20")
    }
}
