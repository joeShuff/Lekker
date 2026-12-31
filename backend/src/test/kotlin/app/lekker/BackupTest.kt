package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.backup.BACKED_UP
import app.lekker.backup.BackupsDto
import app.lekker.backup.LEFT_OUT
import app.lekker.backup.USERS
import app.lekker.backup.long
import app.lekker.backup.text
import app.lekker.backup.with
import app.lekker.core.Db
import app.lekker.core.EventBus
import app.lekker.history.HistoryEntry
import app.lekker.photos.PhotoDto
import app.lekker.plan.MealEventDto
import app.lekker.recipes.RecipeDetail
import app.lekker.recipes.RecipeSummary
import app.lekker.shopping.ItemChange
import app.lekker.shopping.ShoppingItemDto
import app.lekker.shopping.ShoppingListSummary
import app.lekker.stock.LocationDto
import app.lekker.stock.StockItemDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.OffsetDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupTest {
    @Test
    fun `every table is either backed up or left out on purpose, and no id in one is missed`() = lekkerTest {
        signedIn()
        val tables = column("SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'")
        assertEquals(tables.toSet(), BACKED_UP.map { it.name }.toSet() + LEFT_OUT.keys, "Add new tables to BACKED_UP or LEFT_OUT in BackupContents.kt")

        for (t in BACKED_UP) {
            val ids = column("SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = '${t.name}' AND column_name LIKE '%\\_id'")
            val foreignKeys = column(
                """SELECT a.attname || ' ' || c.confrelid::regclass FROM pg_constraint c JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
                   WHERE c.contype = 'f' AND c.conrelid = '${t.name}'::regclass AND a.attname NOT IN ('household_id', 'name_key')""",
            ).map { it.split(' ') }
            assertEquals((ids + foreignKeys.map { it[0] }).toSet() - "household_id", t.refs.keys, "The ids in ${t.name}")
            for ((column, target) in foreignKeys) assertEquals(target, t.refs.getValue(column).table, "${t.name}.$column")
            // A row can only be put in after the ones it points at.
            for (ref in t.refs.values.map { it.table }.filter { it != USERS && it.isNotEmpty() }) {
                assertTrue(BACKED_UP.indexOfFirst { it.name == ref } <= BACKED_UP.indexOf(t), "${t.name} comes before $ref")
            }
        }
    }

    @Test
    fun `a whole household comes back, in a new one of its own`() = lekkerTest {
        // Someone else's first, so no id is the same as its place in the list.
        val ann = signedIn("ann@example.com", "Ann", "Ann's")
        fillHousehold(ann)
        val joe = signedIn("joe@example.com", "Joe", inviteCode = ann.invite())
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Home"))
        fillHousehold(joe)
        val home = joe.me().currentHouseholdId!!
        val before = joe.everything()

        val made = joe.postJson<BackupsDto>("/api/household/backups").backups.single()
        assertEquals(listOf(2, 2, 1), listOf(made.recipes, made.meals, made.photos))
        assertEquals("Joe", made.madeBy)
        assertEquals(before, joe.everything(), "Making a backup, with its restore test, changes nothing")
        assertEquals("2", column("SELECT count(*) FROM households").single())

        val me = joe.postJson<MeResponse>("/api/household/backups/${made.id}/restore")
        val restored = me.currentHouseholdId!!
        assertNotEquals(home, restored)
        val new = me.households.single { it.id == restored }
        assertTrue(Regex("""Home \(backup, \d+ \w+ \d{4}\)""").matches(new.name), new.name)
        assertEquals("owner", new.role)

        for (t in BACKED_UP) {
            val counts = listOf(home, restored).map { column("SELECT count(*) FROM ${t.name} WHERE ${t.where.replace("?", "$it")}").single().toInt() }
            assertTrue(counts[0] > 0, "The test puts nothing in ${t.name}")
            assertEquals(counts[0], counts[1], t.name)
            // Nothing in the new household points into another one.
            for ((column, ref) in t.refs.filterValues { it.table != USERS && it.table.isNotEmpty() }) {
                val target = BACKED_UP.single { it.name == ref.table }
                val stray = "SELECT count(*) FROM ${t.name} t WHERE ${t.where.replace("?", "$restored")} AND EXISTS (SELECT 1 FROM ${target.name} x WHERE x.id = t.$column) " +
                    "AND t.$column NOT IN (SELECT id FROM ${target.name} WHERE ${target.where.replace("?", "$restored")})"
                assertEquals("0", column(stray).single(), "${t.name}.$column")
            }
        }
        assertEquals(before, joe.everything(), "The restored household shows the same as the old one")

        // Its history can still be undone: that puts back a meal, its photo, a batch and a swap from ids kept as JSON.
        joe.undoPlan()
        val undone = joe.everything().withoutTimes()
        joe.putJson<MeResponse>("/api/households/current", obj("householdId" to home))
        joe.undoPlan()
        assertEquals(joe.everything().withoutTimes(), undone)
        assertTrue("\"date\":\"2026-12-23\"" in undone.lines().single { it.startsWith("[{\"id\":0,\"date\"") }, undone)
        assertEquals("1", column("SELECT count(*) FROM meal_photos p JOIN meal_plan m ON m.id = p.meal_id JOIN photos f ON f.id = p.photo_id WHERE m.household_id = $restored AND f.household_id = $restored AND m.date = '2026-12-23'").single())
        joe.putJson<MeResponse>("/api/households/current", obj("householdId" to restored))

        // The links inside step text, and what was learned about the shop, are about the new ingredients.
        val onion = column("SELECT id FROM ingredients WHERE household_id = $restored AND name = 'Onion'").single()
        val step = column("SELECT text FROM recipe_steps s JOIN recipes r ON r.id = s.recipe_id WHERE r.household_id = $restored AND text LIKE '%{{%'").single()
        assertEquals("Fry {{ingredient:$onion|1|}} well, then the rest of {{ingredient:$onion}}", step)
        assertEquals(listOf("i:$onion"), column("SELECT item_key FROM shop_checkoffs WHERE household_id = $restored"))
        val removed = column("SELECT details->'item'->>'listId' FROM shopping_item_events WHERE household_id = $restored AND kind = 'removed'").single()
        assertEquals(restored.toString(), column("SELECT household_id FROM shopping_lists WHERE id = $removed").single())
        val linked = column("SELECT lekker_id FROM import_links WHERE household_id = $restored AND kind = 'recipes'").single()
        assertEquals(restored.toString(), column("SELECT household_id FROM recipes WHERE id = $linked").single())

        // Restored again from the same backup, it gets a name of its own.
        joe.putJson<MeResponse>("/api/households/current", obj("householdId" to home))
        val again = joe.postJson<MeResponse>("/api/household/backups/${made.id}/restore")
        assertEquals("${new.name} 2", again.households.single { it.id == again.currentHouseholdId }.name)

        // Its photo is a copy, so deleting one household's never touches the other's.
        val photo = joe.getJson<List<RecipeSummary>>("/api/recipes").mapNotNull { it.coverPhotoId }.single()
        assertEquals(HttpStatusCode.OK, joe.get("/api/photos/$photo?size=thumb").status)
        assertEquals(2, column("SELECT file_name FROM photos WHERE household_id IN ($home, $restored)").toSet().size)
    }

    @Test
    fun `a downloaded backup can start someone off on another server`() = lekkerTest {
        val joe = signedIn()
        fillHousehold(joe)
        val before = joe.everything()
        val backup = joe.backupFile()

        resetDb()
        val sam = signedIn("sam@example.com", "Sam", household = null)
        val res = sam.upload(backup).ensureOk().body<MeResponse>()
        assertEquals("Home", res.households.single().name)
        // Sam isn't in the backup, and Joe isn't on this server.
        fun String.withoutJoe() = replace(Regex(""","\w+":"Joe""""), "")
        assertEquals(before.withoutJoe(), sam.everything().withoutJoe())
        assertEquals("0", column("SELECT count(*) FROM recipes WHERE created_by IS NOT NULL").single())
    }

    @Test
    fun `people are only recognised when they share a household with whoever restores it`() = lekkerTest {
        val ann = signedIn("ann@example.com", "Ann")
        ann.postJson<RecipeDetail>("/api/recipes", bolognese())
        val backup = ann.backupFile()
        val bob = signedIn("bob@example.com", "Bob", inviteCode = ann.invite())
        val eve = stranger(ann)

        val annId = ann.me().id
        fun madeBy(household: Long) = column("SELECT coalesce(created_by, 0) FROM recipes WHERE household_id = $household").single().toLong()
        assertEquals(annId, madeBy(bob.upload(backup).ensureOk().body<MeResponse>().currentHouseholdId!!))
        assertEquals(0, madeBy(eve.upload(backup).ensureOk().body<MeResponse>().currentHouseholdId!!))
    }

    @Test
    fun `a file made to reach other households or the disk can't`() = lekkerTest {
        val ann = signedIn("ann@example.com", "Ann", "Ann's")
        val secret = ann.postJson<RecipeDetail>("/api/recipes", bolognese())
        val annHousehold = ann.me().currentHouseholdId!!
        val annList = ann.getJson<List<ShoppingListSummary>>("/api/shopping-lists").first().id
        val eve = stranger(ann)
        eve.postJson<RecipeDetail>("/api/recipes", bolognese("photoIds" to listOf(eve.photo())))
        val list = eve.getJson<List<ShoppingListSummary>>("/api/shopping-lists").first().id
        eve.postJson<ShoppingItemDto>("/api/shopping-lists/$list/items", obj("text" to "Milk"))
        val good = eve.backupFile()
        val annsData = ann.everything()

        // Rows that say they're Ann's, or point at hers.
        val stolen = good.changing("shopping_items") { it.with("household_id", JsonPrimitive(annHousehold)).with("recipe_id", JsonPrimitive(secret.id)) }
            .changing("recipes") { it.with("household_id", JsonPrimitive(annHousehold)) }
            .changing("recipe_steps") { it.with("text", JsonPrimitive("{{ingredient:${secret.ingredients.first().ingredientId}|2|kg}}")) }
        val me = eve.upload(stolen).ensureOk().body<MeResponse>()
        assertEquals("t", column("SELECT recipe_id IS NULL FROM shopping_items WHERE household_id = ${me.currentHouseholdId}").single())
        assertEquals(setOf("2 kg"), eve.getJson<RecipeDetail>("/api/recipes/${eve.getJson<List<RecipeSummary>>("/api/recipes").single().id}").steps.map { it.text }.toSet())
        // An item on Ann's list goes: its list isn't in the backup.
        val gone = eve.upload(good.changing("shopping_items") { it.with("list_id", JsonPrimitive(annList)) }).ensureOk().body<MeResponse>()
        assertEquals("0", column("SELECT count(*) FROM shopping_items WHERE household_id = ${gone.currentHouseholdId}").single())
        assertEquals(annsData, ann.everything())

        // Photos that are something else, or somewhere else.
        val households = eve.me().households.size
        val outside = File(testConfig.dataDir, "outside.jpg").apply { delete() }
        for (bad in listOf(
            good.changing("photos") { it.with("content_type", JsonPrimitive("text/html")) },
            good.changing("photos") { it.with("file_name", JsonPrimitive("x./../../outside.jpg")) },
            good.changing("recipes") { it.with("servings", JsonPrimitive("lots")) },
            good.copyOf(good.size / 2),
            "not a zip".toByteArray(),
            good.without("lekker-backup.json"),
            good.replacing("lekker-backup.json") { it.replace(Regex("\"schema\":\\d+"), "\"schema\":9999") },
        )) {
            val res = eve.upload(bad)
            assertEquals(HttpStatusCode.BadRequest, res.status, res.bodyAsText())
        }
        eve.upload(good.adding("photos/../../outside.jpg", "gotcha")).ensureOk()
        assertTrue(!outside.exists())
        assertEquals(households + 1, eve.me().households.size, "One that fails leaves no household behind")
    }

    @Test
    fun `a backup from an older version gets the defaults of anything added since`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        val old = joe.backupFile()
            .changing("ingredients") { JsonObject(it - "bulk_stored") }
            .without("data/loyalty_cards.json")
            .replacing("lekker-backup.json") { it.replace(Regex("\"schema\":\\d+"), "\"schema\":5").replace("\"oven_scale\":\"celsius\",", "") }
        val me = joe.upload(old).ensureOk().body<MeResponse>()
        assertEquals("celsius", me.households.single { it.id == me.currentHouseholdId }.ovenScale)
        assertEquals(1, joe.getJson<List<RecipeSummary>>("/api/recipes").size)
    }

    @Test
    fun `backups are made on schedule, and only the newest are kept`() = lekkerTest {
        val joe = signedIn()
        val home = joe.me().currentHouseholdId!!
        val folder = File(testConfig.dataDir, "backups/$home").apply { deleteRecursively() }
        sql("UPDATE households SET created_at = '2026-01-01'")
        val services = Services(testConfig, EventBus())
        suspend fun at(time: String) = services.backups.makeDue(OffsetDateTime.parse(time))
        suspend fun made() = joe.getJson<BackupsDto>("/api/household/backups").backups.map { it.madeAt.take(16) }

        val settings = joe.getJson<BackupsDto>("/api/household/backups").settings
        assertEquals(listOf("daily", "7"), listOf(settings.every, settings.keep.toString()))
        at("2026-06-01T01:59:00Z") // 2:59 in the UK, but there's none from the night before
        at("2026-06-01T02:01:00Z") // 3:01
        at("2026-06-01T12:00:00Z")
        at("2026-06-02T01:00:00Z")
        assertEquals(listOf("2026-06-01T02:01", "2026-06-01T01:59"), made())

        joe.putJson<BackupsDto>("/api/household/backups/settings", obj("every" to "weekly", "keep" to 2))
        at("2026-06-07T12:00:00Z")
        assertEquals("2026-06-01T02:01", made().first())
        at("2026-06-08T12:00:00Z")
        assertEquals(listOf("2026-06-08T12:00", "2026-06-01T02:01"), made())
        assertEquals(2, folder.list()!!.size, "The files of old ones go too")

        joe.putJson<BackupsDto>("/api/household/backups/settings", obj("every" to "off", "keep" to 2))
        at("2026-07-08T12:00:00Z")
        assertEquals(2, made().size)

        val changes = joe.getJson<List<HistoryEntry>>("/api/household/history").mapNotNull { it.event }.filter { it.kind == "settings_changed" }.map { it.details.changes }
        assertEquals(listOf(ItemChange("backups", "weekly", "off")), changes.first())

        // Ones made by hand don't push out the automatic ones.
        repeat(6) { joe.postJson<BackupsDto>("/api/household/backups") }
        assertEquals(listOf(2, 5), joe.getJson<BackupsDto>("/api/household/backups").backups.groupBy { it.automatic }.let { listOf(it[true]!!.size, it[false]!!.size) })

        for (bad in listOf("every" to "hourly", "keep" to 0, "keep" to 31)) {
            val res = joe.put("/api/household/backups/settings") { jsonBody(mapOf("every" to "daily", "keep" to 7) + bad) }
            assertEquals(HttpStatusCode.BadRequest, res.status)
        }
    }

    @Test
    fun `a backup that wouldn't restore isn't kept, and says so until one works`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<RecipeDetail>("/api/recipes", bolognese())
        sql("UPDATE households SET created_at = '2026-01-01'")
        val services = Services(testConfig, EventBus())
        // Refuses any new recipe, so the restore test fails.
        sql("ALTER TABLE recipes ADD CONSTRAINT broken CHECK (id < 0) NOT VALID")
        try {
            services.backups.makeDue(OffsetDateTime.parse("2026-06-01T12:00:00Z"))
        } finally {
            sql("ALTER TABLE recipes DROP CONSTRAINT broken")
        }
        val failed = joe.getJson<BackupsDto>("/api/household/backups")
        assertEquals("2026-06-01T12:00:00Z", failed.failedAt)
        assertEquals(0, failed.backups.size)
        assertEquals("1", column("SELECT count(*) FROM households").single())

        services.backups.makeDue(OffsetDateTime.parse("2026-06-01T12:30:00Z")) // too soon to try again
        assertNotNull(joe.getJson<BackupsDto>("/api/household/backups").failedAt)
        services.backups.makeDue(OffsetDateTime.parse("2026-06-01T13:05:00Z"))
        val fixed = joe.getJson<BackupsDto>("/api/household/backups")
        assertNull(fixed.failedAt)
        assertEquals(1, fixed.backups.size)
    }

    @Test
    fun `backups are only for people in the household, signed in`() = lekkerTest {
        val ann = signedIn("ann@example.com", "Ann")
        val id = ann.postJson<BackupsDto>("/api/household/backups").backups.single().id
        val eve = stranger(ann)
        assertEquals(HttpStatusCode.NotFound, eve.get("/api/household/backups/$id/file").status)
        assertEquals(HttpStatusCode.NotFound, eve.post("/api/household/backups/$id/restore").status)
        assertEquals(0, eve.getJson<BackupsDto>("/api/household/backups").backups.size)

        val key = ann.postJson<JsonObject>("/api/tokens", obj("name" to "HA")).text("token")
        val assistant = newClient()
        for (path in listOf("/api/household/backups", "/api/household/backups/$id/file")) {
            assertEquals(HttpStatusCode.Unauthorized, assistant.get(path) { header("Authorization", "Bearer $key") }.status)
        }
        assertEquals(HttpStatusCode.Unauthorized, newClient().upload(ByteArray(10)).status)

        // Nothing in the file could let anyone in.
        val text = ann.backupFile().entries().filterKeys { it.endsWith(".json") }.values.joinToString { it.decodeToString() }
        for (secret in column("SELECT password_hash FROM users UNION SELECT token_hash FROM api_tokens UNION SELECT token_hash FROM sessions")) assertTrue(secret !in text)
    }

    /** Puts at least one row in every table that's backed up. */
    private suspend fun fillHousehold(c: HttpClient) {
        val roux = c.postJson<RecipeDetail>("/api/recipes", obj("name" to "Roux", "ingredients" to listOf(mapOf("name" to "Flour", "amount" to 100, "unit" to "g"))))
        val photo = c.photo()
        val curry = c.postJson<RecipeDetail>("/api/recipes", obj(
            "name" to "Curry", "tags" to listOf("dinner"), "photoIds" to listOf(photo), "notes" to "Isn't \"mild\" \\ 🌶",
            "ingredients" to listOf(mapOf("name" to "Onion", "amount" to 2), mapOf("name" to "Curry roux", "madeFrom" to mapOf("recipeId" to roux.id, "servings" to 2))),
            "steps" to listOf(mapOf("text" to "Fry {{Onion|1}} well, then the rest of {{Onion}}", "photoId" to photo), mapOf("text" to "Eat")),
        ))
        val onion = curry.ingredients.first().ingredientId
        val shop = c.postJson<List<JsonObject>>("/api/shops", obj("name" to "Aldi")).single().long("id")!!
        val list = c.postJson<JsonObject>("/api/shopping-lists", obj("name" to "Big shop", "shopId" to shop)).long("id")!!
        suspend fun add(item: JsonObject) = c.postJson<ShoppingItemDto>("/api/shopping-lists/$list/items", item).id
        val bought = add(obj("ingredientId" to onion, "amount" to 3, "recipeId" to curry.id))
        c.post("/api/shopping-items/$bought/check") { jsonBody(obj("shopId" to shop)) }.ensureOk()
        add(obj("name" to "Tomatoes", "note" to "on the vine", "tags" to listOf("treat")))
        c.deleteOk("/api/shopping-items/${add(obj("name" to "Mistake", "ingredientId" to onion))}")
        val freezer = c.getJson<List<LocationDto>>("/api/storage").first().id
        val batch = c.postJson<StockItemDto>("/api/stock", obj("locationId" to freezer, "recipeId" to curry.id, "quantity" to 2)).id
        val meal = c.postJson<JsonObject>("/api/meal-plan", obj("date" to "2026-12-21", "recipeId" to curry.id)).long("id")!!
        val leftovers = c.postJson<JsonObject>("/api/meal-plan", obj("date" to "2026-12-22", "stockItemId" to batch, "title" to "Leftovers")).long("id")!!
        // A plan history with every kind of id in it: a swap, a batch eaten, photos changed and a meal removed.
        c.postJson<JsonObject>("/api/meal-plan/$meal/move", obj("date" to "2026-12-22", "swap" to true))
        c.post("/api/meal-plan/$leftovers/done") { jsonBody(obj("useStock" to true)) }.ensureOk()
        val removed = c.postJson<JsonObject>("/api/meal-plan", obj("date" to "2026-12-23", "recipeId" to curry.id)).long("id")!!
        c.patchJson<JsonObject>("/api/meal-plan/$removed", obj("photoIds" to listOf(photo)))
        c.deleteOk("/api/meal-plan/$removed")
        c.postJson<JsonObject>("/api/loyalty-cards", obj("name" to "Aldi", "number" to "123", "shopId" to shop))
        val home = c.me().currentHouseholdId!!
        sql("INSERT INTO meal_photos (meal_id, photo_id, position) VALUES ($meal, $photo, 0)")
        sql("INSERT INTO keep_times (household_id, name_key, name, days) VALUES ($home, 'milk', 'Milk', 5)")
        sql("INSERT INTO rebuy_choices (household_id, name_key, name, hidden) VALUES ($home, 'milk', 'Milk', true)")
        sql("INSERT INTO import_links VALUES ($home, 'tandoor', 'recipes', '7', ${curry.id}), ($home, 'tandoor', 'meals', '7', $meal)")
    }

    /** What the app shows of the household, without ids, times or the backups themselves. */
    private suspend fun HttpClient.everything(): String {
        val recipes = getJson<List<RecipeSummary>>("/api/recipes").map { "/api/recipes/${it.id}" }.sorted()
        val lists = getJson<List<ShoppingListSummary>>("/api/shopping-lists").map { "/api/shopping-lists/${it.id}" }
        val paths = recipes + lists + listOf(
            "/api/ingredients", "/api/categories", "/api/shops", "/api/shopping-history", "/api/meal-plan/changes", "/api/storage", "/api/stock",
            "/api/meal-plan?from=2026-12-01&to=2026-12-31", "/api/loyalty-cards", "/api/household/history",
        )
        return paths.map { path ->
            get(path).ensureOk().bodyAsText()
                .replace(Regex(""""(id|\w+Ids?)":(\[[\d,]*]|\d+)"""), "\"id\":0").replace(Regex("""ingredient:\d+"""), "ingredient:0")
                .replace(Regex("""("field":"photos","to":)"\d+""""), "$1\"0\"")
        }.joinToString("\n")
    }

    /** Undoes everything on the plan's history that can be, newest first. */
    private suspend fun HttpClient.undoPlan() {
        repeat(3) {
            val next = getJson<List<MealEventDto>>("/api/meal-plan/changes").first { it.canUndo && it.details.undoes == null }
            post("/api/meal-plan/changes/${next.id}/undo").ensureOk()
        }
    }

    private fun String.withoutTimes() = replace(Regex("""\d{4}-\d\d-\d\dT[\d:.]+Z"""), "")

    /** Eve, who isn't in [host]'s household. Only an invite lets her sign up, so she uses one and leaves. */
    private suspend fun ApplicationTestBuilder.stranger(host: HttpClient): HttpClient {
        val eve = signedIn("eve@example.com", "Eve", inviteCode = host.invite())
        eve.deleteOk("/api/household/members/${eve.me().id}")
        eve.postJson<MeResponse>("/api/households", mapOf("name" to "Eve's"))
        return eve
    }

    private suspend fun HttpClient.me() = getJson<MeResponse>("/api/me")
    private suspend fun HttpClient.invite() = postJson<JsonObject>("/api/household/invites").text("code")!!

    private suspend fun HttpClient.photo(): Long = submitFormWithBinaryData("/api/photos", formData {
        append("file", pngBytes(20, 10), Headers.build {
            append(HttpHeaders.ContentType, "image/png")
            append(HttpHeaders.ContentDisposition, "filename=\"dinner.png\"")
        })
    }).ensureOk().body<PhotoDto>().id

    private suspend fun HttpClient.backupFile(): ByteArray {
        val id = postJson<BackupsDto>("/api/household/backups").backups.first().id
        val res = get("/api/household/backups/$id/file").ensureOk()
        assertTrue(Regex("""attachment; filename=lekker-[a-z0-9-]+-\d{4}-\d\d-\d\d\.zip""").matches(res.headers[HttpHeaders.ContentDisposition]!!))
        return res.readRawBytes()
    }

    private suspend fun HttpClient.upload(backup: ByteArray): HttpResponse = submitFormWithBinaryData("/api/backups/restore", formData {
        append("file", backup, Headers.build { append(HttpHeaders.ContentDisposition, "filename=\"backup.zip\"") })
    })

    private fun ByteArray.entries(): Map<String, ByteArray> = ZipInputStream(ByteArrayInputStream(this)).use { zip ->
        generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
    }

    private fun Map<String, ByteArray>.zipped(): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip -> forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes) } }
    }.toByteArray()

    private fun ByteArray.replacing(entry: String, change: (String) -> String): ByteArray =
        (entries() + (entry to change(entries().getValue(entry).decodeToString()).toByteArray())).zipped()

    private fun ByteArray.changing(table: String, change: (JsonObject) -> JsonObject): ByteArray =
        replacing("data/$table.json") { json.encodeToString(json.decodeFromString<List<JsonObject>>(it).map(change)) }

    private fun ByteArray.without(entry: String) = (entries() - entry).zipped()
    private fun ByteArray.adding(entry: String, text: String) = (entries() + (entry to text.toByteArray())).zipped()

    private fun column(query: String): List<String> = Db.dataSource.connection.use { c ->
        c.createStatement().executeQuery(query).use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
    }

    private fun sql(statement: String) {
        Db.dataSource.connection.use { it.createStatement().execute(statement) }
    }
}
