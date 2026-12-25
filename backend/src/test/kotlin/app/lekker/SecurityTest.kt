package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.auth.NewApiToken
import app.lekker.household.Invite
import app.lekker.imports.ImportProblem
import app.lekker.imports.SafeHttp
import app.lekker.imports.providers.tandoor.TandoorCleanup
import app.lekker.imports.providers.tandoor.TandoorClient
import app.lekker.imports.providers.tandoor.TandoorExport
import app.lekker.photos.PhotoDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.StepLinks
import app.lekker.recipes.UsedIngredient
import app.lekker.recipes.recipeUses
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListDetail
import app.lekker.shopping.ShoppingListSummary
import app.lekker.units.IngredientLineParser
import io.ktor.client.HttpClient
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.readLine
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.time.Duration
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlin.time.measureTime

/** What people outside a household, or taken out of one, mustn't be able to do. */
class SecurityTest {
    private suspend fun HttpClient.listId() = getJson<List<ShoppingListSummary>>("/api/shopping-lists").first().id
    private suspend fun HttpClient.invite() = postJson<Invite>("/api/household/invites").code
    private suspend fun HttpClient.openInvite() = postJson<Invite>("/api/household/invites", mapOf("singleUse" to false)).code
    private suspend fun HttpClient.id() = getJson<MeResponse>("/api/me").id
    private suspend fun HttpClient.join(code: String, ageMs: Long? = null): HttpResponse = post("/api/households/join") {
        ageMs?.let {
            header("Idempotency-Key", "join-0001")
            header("Lekker-Change-Age", it)
        }
        jsonBody(mapOf("code" to code))
    }

    /** Someone with an account and a household of their own. */
    private suspend fun ApplicationTestBuilder.stranger(joe: HttpClient): HttpClient =
        signedIn("sam@example.com", "Sam", inviteCode = joe.invite()).also { it.postJson<MeResponse>("/api/households", mapOf("name" to "Elsewhere")) }

    private fun fast(what: String, block: () -> Unit) {
        val took = measureTime(block)
        assertTrue(took < 2.seconds, "$what took $took")
    }

    @Test
    fun `an upload can't choose where it's written`() = lekkerTest {
        val joe = signedIn()
        val outside = File(testConfig.dataDir, "outside.txt").apply { delete() }
        val res = joe.submitFormWithBinaryData("/api/import/tandoor/export", formData {
            for (name in listOf("file", "../../../outside.txt")) {
                append("\"$name\"", "hello".toByteArray(), Headers.build { append(HttpHeaders.ContentDisposition, "filename=\"a.zip\"") })
            }
        })
        val id = Regex("\"id\":(\\d+)").find(res.bodyAsText())?.groupValues?.get(1)?.toLong()
        if (id != null) joe.awaitRun(id)
        assertFalse(outside.exists(), "wrote ${outside.path}")
    }

    @Test
    fun `a shopping item can't point at another household's recipe`() = lekkerTest {
        val joe = signedIn()
        val secret = joe.postJson<RecipeDetail>("/api/recipes", mapOf("name" to "Secret sauce"))
        val sam = stranger(joe)
        val res = sam.post("/api/shopping-lists/${sam.listId()}/items") { jsonBody(mapOf("name" to "Milk", "recipeId" to secret.id)) }
        assertEquals(HttpStatusCode.BadRequest, res.status)
        assertTrue(sam.getJson<ShoppingListDetail>("/api/shopping-lists/${sam.listId()}").items.none { it.recipeName != null })
    }

    @Test
    fun `an old invite can't be used by saying it was used in time`() = lekkerTest {
        val joe = signedIn()
        val code = joe.invite()
        val sam = stranger(joe)
        app.lekker.core.Db.dataSource.connection.use { it.createStatement().execute("UPDATE household_invites SET expires_at = now() - interval '1 day'") }
        assertEquals(HttpStatusCode.BadRequest, sam.join(code).status)
        assertEquals(HttpStatusCode.BadRequest, sam.join(code, Duration.ofDays(3).toMillis()).status)
    }

    @Test
    fun `an invite lets one person in`() = lekkerTest {
        val joe = signedIn()
        val code = joe.invite()
        // Joe trying the link, or a sign-up that's refused, doesn't use it up.
        assertEquals(HttpStatusCode.OK, joe.join(code).status)
        val taken = mapOf("email" to "joe@example.com", "password" to "password123", "displayName" to "Sam", "inviteCode" to code)
        assertEquals(HttpStatusCode.Conflict, newClient().post("/api/auth/register") { jsonBody(taken) }.status)

        val others = listOf("sam", "alex", "kim").map { signedIn("$it@example.com", it, inviteCode = joe.invite()) }
        others.forEach { joe.deleteOk("/api/household/members/${it.id()}") }
        val answers = coroutineScope { others.map { async { it.join(code).status } }.awaitAll() }
        assertEquals(1, answers.count { it == HttpStatusCode.OK }, "$answers")
        assertEquals(2, answers.count { it == HttpStatusCode.BadRequest }, "$answers")
        assertEquals(listOf(others[answers.indexOf(HttpStatusCode.OK)].id()), usersOf(code), "Who joined is kept")
    }

    @Test
    fun `an unlimited invite works until someone who joined with it is taken out`() = lekkerTest {
        val joe = signedIn()
        val code = joe.openInvite()
        val other = joe.openInvite()
        val sam = signedIn("sam@example.com", "Sam", inviteCode = code)
        val alex = signedIn("alex@example.com", "Alex", inviteCode = code)
        assertEquals(listOf(sam.id(), alex.id()), usersOf(code))

        joe.deleteOk("/api/household/members/${sam.id()}")
        assertEquals(HttpStatusCode.BadRequest, sam.join(code).status)
        signedIn("kim@example.com", "Kim", inviteCode = other)
        assertEquals(listOf(sam.id(), alex.id()), usersOf(code), "The record stays")
    }

    private fun usersOf(code: String): List<Long> = app.lekker.core.Db.dataSource.connection.use { c ->
        c.prepareStatement("SELECT user_id FROM household_invite_uses WHERE code = ? ORDER BY id").apply { setString(1, code) }
            .executeQuery().let { rows -> generateSequence { if (rows.next()) rows.getLong(1) else null }.toList() }
    }

    @Test
    fun `someone taken out of a household can't use its old invites or share its recipes`() = lekkerTest {
        val joe = signedIn()
        val pie = joe.postJson<RecipeDetail>("/api/recipes", mapOf("name" to "Pie"))
        val cake = joe.postJson<RecipeDetail>("/api/recipes", mapOf("name" to "Cake"))
        val joes = joe.postJson<RecipeShare>("/api/recipes/${cake.id}/share")
        val joinedWith = joe.invite()
        val sam = signedIn("sam@example.com", "Sam", inviteCode = joinedWith)
        val samsInvite = sam.invite()
        val forAlex = joe.invite()
        val sams = sam.postJson<RecipeShare>("/api/recipes/${pie.id}/share")
        joe.deleteOk("/api/household/members/${sam.getJson<MeResponse>("/api/me").id}")

        assertEquals(HttpStatusCode.BadRequest, sam.join(joinedWith).status)
        assertEquals(HttpStatusCode.BadRequest, sam.join(samsInvite).status)
        signedIn("alex@example.com", "Alex", inviteCode = forAlex) // Joe made this one, so it still works
        assertEquals(HttpStatusCode.NotFound, sam.get("/api/shared/${sams.token}").status)
        assertEquals(HttpStatusCode.OK, sam.get("/api/shared/${joes.token}").status, "Joe's own link still works")
    }

    @Test
    fun `an API key can't make recipes public`() = lekkerTest {
        val joe = signedIn()
        val pie = joe.postJson<RecipeDetail>("/api/recipes", mapOf("name" to "Pie"))
        val key = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Home Assistant")).token
        val ha = newClient().config { defaultRequest { header("Authorization", "Bearer $key") } }
        assertEquals(HttpStatusCode.Unauthorized, ha.post("/api/recipes/${pie.id}/share").status)
        joe.postJson<RecipeShare>("/api/recipes/${pie.id}/share")
        assertEquals(HttpStatusCode.Unauthorized, ha.patch("/api/recipes/${pie.id}/share") { jsonBody(mapOf("showNotes" to true)) }.status)
    }

    @Test
    fun `a new API key isn't kept anywhere it can be read back`() = lekkerTest {
        val joe = signedIn()
        val res = joe.post("/api/tokens") {
            header("Idempotency-Key", "token-0001")
            jsonBody(mapOf("name" to "Home Assistant"))
        }
        assertEquals(HttpStatusCode.Created, res.status)
        app.lekker.core.Db.dataSource.connection.use { c ->
            val rows = c.createStatement().executeQuery("SELECT body FROM applied_changes")
            assertTrue(rows.next())
            assertNull(rows.getString(1))
        }
    }

    @Test
    fun `guessing a password gets slowed down`() = lekkerTest {
        signedIn()
        val stranger = newClient()
        suspend fun login(email: String, password: String) =
            stranger.post("/api/auth/login") { jsonBody(mapOf("email" to email, "password" to password)) }.status
        val tries = List(11) { login("joe@example.com", "wrong-$it") }
        assertEquals(List(10) { HttpStatusCode.Unauthorized } + HttpStatusCode.TooManyRequests, tries)
        assertEquals(HttpStatusCode.TooManyRequests, login(" JOE@example.com", "password123"))
        assertEquals(HttpStatusCode.Unauthorized, login("someone@example.com", "password123"))
    }

    @Test
    fun `big request bodies are turned away before anyone signs in`() = lekkerTest {
        val stranger = newClient()
        val long = "{\"email\":\"a@b.c\",\"password\":\"${"x".repeat(5_000_000)}\"}"
        val plain = stranger.post("/api/auth/login") { contentType(ContentType.Application.Json); setBody(long) }
        assertEquals(HttpStatusCode.PayloadTooLarge, plain.status)
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(long.toByteArray()) } }.toByteArray()
        val bomb = stranger.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.ContentEncoding, "gzip")
            setBody(zipped)
        }
        assertEquals(HttpStatusCode.BadRequest, bomb.status, bomb.bodyAsText())
    }

    @Test
    fun `a small file that unpacks to an enormous picture is refused`() = lekkerTest {
        val joe = signedIn()
        // One bit a pixel, so the test itself stays small.
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(12_000, 12_000, BufferedImage.TYPE_BYTE_BINARY), "png", it) }.toByteArray()
        assertTrue(png.size < 200_000)
        for (path in listOf("/api/photos", "/api/loyalty-cards/scan")) {
            val res = joe.submitFormWithBinaryData(path, formData {
                append("photo", png, Headers.build {
                    append(HttpHeaders.ContentType, "image/png")
                    append(HttpHeaders.ContentDisposition, "filename=\"a.png\"")
                })
            })
            assertEquals(HttpStatusCode.BadRequest, res.status, path)
            assertTrue("too big" in res.bodyAsText(), res.bodyAsText())
        }
    }

    @Test
    fun `awkward text doesn't tie up the server`() {
        val spaces = " ".repeat(1500)
        fast("a link that never closes") { StepLinks.resolve("{{$spaces", emptyList()) }
        fast("many stored links that never close") { StepLinks.storedLink.findAll("{{ingredient:1||".repeat(40_000)).count() }
        fast("brackets that never close") { IngredientLineParser.parse("1 x " + "(".repeat(60_000)) }
        fast("a gap before the brackets") { IngredientLineParser.parse("1 x$spaces".repeat(40)) }
    }

    @Test
    fun `recipes made from each other many times over are added up quickly`() = lekkerTest {
        val joe = signedIn()
        val ids = mutableListOf<Long>()
        repeat(14) { i ->
            val lines = if (i == 0) listOf(mapOf("name" to "Salt", "amount" to 1, "unit" to "g"))
            else List(4) { mapOf("name" to "Part $i $it", "amount" to 1, "madeFrom" to mapOf("recipeId" to ids.last())) }
            ids += joe.postJson<RecipeDetail>("/api/recipes", mapOf("name" to "Layer $i", "ingredients" to lines)).id
        }
        val took = measureTime {
            joe.get("/api/meal-plan/recipe-ingredients?recipeId=${ids.last()}&make=${ids.joinToString(",")}")
        }
        assertTrue(took < 3.seconds, "took $took")
    }

    @Test
    fun `text has a sensible length`() = lekkerTest {
        val joe = signedIn()
        val long = "x".repeat(30_000)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/recipes") { jsonBody(mapOf("name" to "Pie", "steps" to listOf(mapOf("text" to long)))) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/shopping-lists/${joe.listId()}/items") { jsonBody(mapOf("name" to long)) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/meal-plan") { jsonBody(mapOf("date" to "2026-12-22", "title" to long)) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/parse-ingredients") { jsonBody(mapOf("lines" to List(2000) { "1 egg" })) }.status)
        assertEquals(HttpStatusCode.BadRequest, joe.post("/api/recipes") {
            jsonBody(mapOf("name" to "Pie", "ingredients" to listOf(mapOf("name" to "Flour", "amount" to 1e300))))
        }.status)
    }

    @Test
    fun `changes stop arriving once someone is out of the household`() = testApplication {
        resetDb()
        application { lekker(testConfig, eventsPingMillis = 100) }
        val joe = signedIn()
        val sam = signedIn("sam@example.com", "Sam", inviteCode = joe.invite())
        val samId = sam.getJson<MeResponse>("/api/me").id
        sam.prepareGet("/api/events").execute { res ->
            val lines = res.bodyAsChannel()
            assertEquals(": ping", lines.readLine()?.trim())
            joe.deleteOk("/api/household/members/$samId")
            withTimeout(5_000) { while (lines.readLine() != null) Unit }
        }
    }

    @Test
    fun `a recipe link's token stays out of the log`() {
        assertEquals("/api/shared/***/photos/3", loggedPath("/api/shared/abc-123/photos/3"))
        assertEquals("/api/recipes/3", loggedPath("/api/recipes/3"))
    }

    @Test
    fun `addresses that lead back to the home network aren't public`() {
        for (a in listOf("64:ff9b::c0a8:101", "2002:c0a8:101::1", "169.254.169.254")) assertFalse(SafeHttp.isPublic(InetAddress.getByName(a)), a)
        assertTrue(SafeHttp.isPublic(InetAddress.getByName("2606:4700::1111")))
        assertFailsWith<ImportProblem> { TandoorClient("http://169.254.169.254/", "key") }
    }

    @Test
    fun `a file that unpacks to far more than its size is refused`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("recipe.json"))
            repeat(20) { z.write(ByteArray(1024 * 1024) { 32 }) }
        }
        val file = File.createTempFile("bomb", ".zip").apply { writeBytes(out.toByteArray()) }
        try {
            assertFailsWith<ImportProblem> { TandoorExport.readEntries(file) { _, _, _ -> } }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `signing out clears what the browser kept`() = lekkerTest {
        val joe = signedIn()
        assertEquals("\"cache\"", joe.post("/api/auth/logout").headers["Clear-Site-Data"])
    }

    @Test
    fun `changing a password signs out every other device`() = lekkerTest {
        val joe = signedIn()
        val thief = newClient().also { it.postJson<MeResponse>("/api/auth/login", mapOf("email" to "joe@example.com", "password" to "password123")) }
        val change = { current: String -> mapOf("currentPassword" to current, "newPassword" to "a better one") }
        assertEquals(HttpStatusCode.Forbidden, thief.post("/api/auth/password") { jsonBody(change("not it at all")) }.status)
        assertEquals(HttpStatusCode.NoContent, joe.post("/api/auth/password") { jsonBody(change("password123")) }.status)
        assertEquals(HttpStatusCode.OK, joe.get("/api/me").status)
        assertEquals(HttpStatusCode.Unauthorized, thief.get("/api/me").status)
        assertEquals(HttpStatusCode.Unauthorized, thief.post("/api/auth/login") { jsonBody(mapOf("email" to "joe@example.com", "password" to "password123")) }.status)
        thief.postJson<MeResponse>("/api/auth/login", mapOf("email" to "joe@example.com", "password" to "a better one"))
    }

    @Test
    fun `another site can't make changes with someone's session`() = lekkerTest {
        val joe = signedIn()
        suspend fun invite(from: String) = joe.post("/api/household/invites") { header("Sec-Fetch-Site", from) }.status
        assertEquals(HttpStatusCode.Forbidden, invite("same-site"))
        assertEquals(HttpStatusCode.Forbidden, invite("cross-site"))
        assertTrue(invite("same-origin").isSuccess())
        // A link to Lekker from somewhere else still opens.
        assertEquals(HttpStatusCode.OK, joe.get("/api/me") { header("Sec-Fetch-Site", "cross-site") }.status)
    }

    @Test
    fun `one request can't add any number of items`() = lekkerTest {
        val joe = signedIn()
        val res = joe.post("/api/shopping-lists/${joe.listId()}/items/bulk") {
            jsonBody(mapOf("items" to List(1001) { mapOf("name" to "Milk", "note" to "$it") }))
        }
        assertEquals(HttpStatusCode.BadRequest, res.status)
    }

    @Test
    fun `a new API key can't be made to look old`() = lekkerTest {
        val joe = signedIn()
        val key = joe.post("/api/tokens") {
            header("Idempotency-Key", "token-0001")
            header("Lekker-Change-Age", Duration.ofDays(20).toMillis())
            jsonBody(mapOf("name" to "Old"))
        }.ensureOk().bodyAsText()
        val made = Regex("\"createdAt\":\"([^\"]+)\"").find(key)!!.groupValues[1]
        assertTrue(java.time.OffsetDateTime.parse(made) > java.time.OffsetDateTime.now().minusDays(1), made)
    }

    @Test
    fun `an imported ingredient of any length is tidied quickly`() {
        fast("spaces") { TandoorCleanup.clean(1.0, null, "x" + " ".repeat(200_000) + "y", null) }
        fast("digits") { TandoorCleanup.clean(1.0, null, "x " + "1".repeat(200_000) + "y", " ,".repeat(100_000) + "z") }
    }

    @Test
    fun `recipes made from each other don't multiply what's added up`() {
        // Each recipe is made from the one before, so what they all use together grows with the square of how many there are.
        val lines = (1L..5_000L).associateWith { id -> List(50) { UsedIngredient(id * 50 + it, false, (id - 1).takeIf { it > 0 }) } }
        fast("adding them up") { assertEquals(5_000, recipeUses(lines).size) }
    }
}
