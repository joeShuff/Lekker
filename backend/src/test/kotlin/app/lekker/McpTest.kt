package app.lekker

import app.lekker.auth.ApiTokenDto
import app.lekker.auth.NewApiToken
import app.lekker.ingredients.singularOf
import app.lekker.mcp.McpTools
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class McpTest {
    @Test
    fun `amounts of one are singular`() {
        assertEquals("1 egg", McpTools.amountText(1.0, null, "eggs", null))
        assertEquals("1 chicken breast", McpTools.amountText(0.5 * 2, null, "chicken breasts", null))
        assertEquals("1 onion", McpTools.amountText(1.004, null, "onion", "onions"))
        assertEquals("0.5 egg", McpTools.amountText(0.5, null, "eggs", null))
        assertEquals("2 eggs", McpTools.amountText(2.0, null, "eggs", null))
        assertEquals("2 onions", McpTools.amountText(2.0, null, "onion", "onions"))
        assertEquals("1 clove garlic", McpTools.amountText(1.0, "clove", "garlic", null))
        assertEquals("3 cloves garlic", McpTools.amountText(3.0, "clove", "garlic", null))
        assertEquals("1 hummus", McpTools.amountText(1.0, null, "hummus", null))
    }

    @Test
    fun `singular guesses`() {
        assertEquals("tomato", singularOf("tomatoes"))
        assertEquals("Cherry", singularOf("Cherries"))
        assertEquals("peach", singularOf("peaches"))
        assertEquals("Wrap", singularOf("Wraps"))
        assertEquals("sausage", singularOf("sausages"))
        assertEquals("cress", singularOf("cress"))
        assertEquals("couscous", singularOf("couscous"))
        assertEquals("egg", singularOf("egg"))
    }

    private val modernMeta = mapOf(
        "io.modelcontextprotocol/protocolVersion" to "2026-07-28",
        "io.modelcontextprotocol/clientInfo" to mapOf("name" to "test", "version" to "1"),
        "io.modelcontextprotocol/clientCapabilities" to emptyMap<String, Any>(),
    )

    private suspend fun HttpClient.rpc(
        token: String?, method: String, params: Map<String, Any?> = emptyMap(), modern: Boolean = true, id: Int? = 1,
    ): HttpResponse = post("/api/mcp") {
        token?.let { header("Authorization", "Bearer $it") }
        if (modern) {
            header("MCP-Protocol-Version", "2026-07-28")
            header("Mcp-Method", method)
            (params["name"] as? String)?.let { header("Mcp-Name", it) }
        }
        val p = if (modern) params + ("_meta" to modernMeta) else params
        jsonBody(buildMap {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id)
            put("method", method)
            put("params", p)
        })
    }

    private suspend fun HttpResponse.json(): JsonObject = json.parseToJsonElement(bodyAsText()).jsonObject

    private suspend fun HttpClient.tool(token: String, name: String, args: Map<String, Any?> = emptyMap()): JsonObject {
        val res = rpc(token, "tools/call", mapOf("name" to name, "arguments" to args))
        assertEquals(HttpStatusCode.OK, res.status, res.bodyAsText())
        val result = res.json()["result"]!!.jsonObject
        val text = result["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertEquals("false", result["isError"].toString(), text)
        return json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun `tokens are made, listed and revoked`() = lekkerTest {
        val joe = signedIn()
        val token = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Claude"))
        assertTrue(token.token.startsWith("lk_"))
        val mcp = newClient()
        assertEquals(HttpStatusCode.OK, mcp.rpc(token.token, "server/discover").status)

        val listed = joe.getJson<List<ApiTokenDto>>("/api/tokens")
        assertEquals(listOf("Claude"), listed.map { it.name })
        assertTrue(listed.single().lastUsedAt != null)

        joe.deleteOk("/api/tokens/${token.id}")
        val res = mcp.rpc(token.token, "server/discover")
        assertEquals(HttpStatusCode.Unauthorized, res.status)
        assertTrue(res.headers["WWW-Authenticate"]!!.startsWith("Bearer"))
        assertEquals(HttpStatusCode.Unauthorized, mcp.rpc(null, "tools/list").status)
    }

    @Test
    fun `speaks both protocol eras`() = lekkerTest {
        val joe = signedIn()
        val token = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Claude")).token
        val mcp = newClient()

        val discover = mcp.rpc(token, "server/discover").json()["result"]!!.jsonObject
        assertEquals("complete", discover["resultType"]!!.jsonPrimitive.content)
        assertTrue("2026-07-28" in discover["supportedVersions"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("private", discover["cacheScope"]!!.jsonPrimitive.content)

        // Legacy handshake.
        val init = mcp.rpc(token, "initialize", mapOf("protocolVersion" to "2025-06-18", "capabilities" to emptyMap<String, Any>(),
            "clientInfo" to mapOf("name" to "old", "version" to "1")), modern = false).json()["result"]!!.jsonObject
        assertEquals("2025-06-18", init["protocolVersion"]!!.jsonPrimitive.content)
        assertEquals("lekker", init["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(null, init["resultType"])
        assertEquals(HttpStatusCode.Accepted, mcp.rpc(token, "notifications/initialized", modern = false, id = null).status)
        val legacyTools = mcp.rpc(token, "tools/list", modern = false).json()["result"]!!.jsonObject["tools"]!!.jsonArray
        assertTrue(legacyTools.size >= 10)

        // Modern errors.
        val wrongVersion = mcp.post("/api/mcp") {
            header("Authorization", "Bearer $token")
            jsonBody(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/list",
                "params" to mapOf("_meta" to mapOf("io.modelcontextprotocol/protocolVersion" to "1900-01-01"))))
        }
        assertEquals(HttpStatusCode.BadRequest, wrongVersion.status)
        assertEquals(-32022, wrongVersion.json()["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

        val mismatch = mcp.post("/api/mcp") {
            header("Authorization", "Bearer $token")
            header("Mcp-Method", "tools/call")
            jsonBody(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/list", "params" to mapOf("_meta" to modernMeta)))
        }
        assertEquals(-32020, mismatch.json()["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

        val unknown = mcp.rpc(token, "prompts/list")
        assertEquals(HttpStatusCode.NotFound, unknown.status)
        assertEquals(-32601, unknown.json()["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

        assertEquals(HttpStatusCode.MethodNotAllowed, mcp.get("/api/mcp").status)
        val foreign = mcp.post("/api/mcp") {
            header("Authorization", "Bearer $token")
            header("Origin", "https://evil.example")
            jsonBody(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "server/discover", "params" to mapOf("_meta" to modernMeta)))
        }
        assertEquals(HttpStatusCode.Forbidden, foreign.status)
    }

    @Test
    fun `cook, shop, plan and freeze through the tools`() = lekkerTest {
        val joe = signedIn()
        val token = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Claude")).token
        val mcp = newClient()

        val recipe = mcp.tool(token, "create_recipe", mapOf(
            "name" to "Garlic butter pasta", "servings" to 2, "tags" to listOf("Quick"),
            "ingredients" to listOf("200 g spaghetti", "For the sauce:", "50 g butter", "3 cloves garlic, crushed", "Parmesan (optional)"),
            "steps" to listOf("Boil {{Spaghetti}}.", "Melt {{Butter|25 g}} with the {{Garlic}}, then the rest of the butter."),
        ))
        val id = recipe["recipeId"]!!.jsonPrimitive.long
        val sauce = recipe["ingredients"]!!.jsonArray.map { it.jsonObject }.filter { it["section"]?.jsonPrimitive?.content == "For the sauce" }
        assertEquals(3, sauce.size)

        val doubled = mcp.tool(token, "get_recipe", mapOf("recipeId" to id, "servings" to 4))
        val steps = doubled["steps"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals("Boil 400 g spaghetti.", steps[0])
        assertEquals("Melt 50 g butter with the 6 cloves garlic, then the rest of the butter.", steps[1])

        val found = mcp.tool(token, "search_recipes", mapOf("query" to "garlic quick"))
        assertEquals(1, found["count"]!!.jsonPrimitive.int)

        val renamed = mcp.tool(token, "update_recipe", mapOf("recipeId" to id, "name" to "Garlic pasta"))
        assertEquals("Garlic pasta", renamed["name"]!!.jsonPrimitive.content)
        assertEquals(4, renamed["ingredients"]!!.jsonArray.size)
        assertEquals("Boil 200 g spaghetti.", renamed["steps"]!!.jsonArray[0].jsonPrimitive.content)

        // Shopping
        val added = mcp.tool(token, "add_shopping_items", mapOf("items" to listOf(
            mapOf("text" to "2 l milk", "priority" to "urgent"),
            mapOf("text" to "bread", "note" to "sourdough"),
        )))["added"]!!.jsonArray
        assertEquals("2 l milk", added[0].jsonObject["text"]!!.jsonPrimitive.content)
        mcp.tool(token, "add_recipe_to_shopping_list", mapOf("recipeId" to id))
        val list = mcp.tool(token, "get_shopping_list")
        val items = list["items"]!!.jsonArray.map { it.jsonObject }
        assertEquals(5, items.size) // milk, bread and three non-optional ingredients
        assertTrue(items.none { it["text"]!!.jsonPrimitive.content.contains("Parmesan") })

        val bread = items.single { it["text"]!!.jsonPrimitive.content == "bread" }["itemId"]!!.jsonPrimitive.long
        mcp.tool(token, "update_shopping_item", mapOf("itemId" to bread, "priority" to "optional"))
        mcp.tool(token, "check_shopping_items", mapOf("itemIds" to listOf(bread)))
        assertEquals(4, mcp.tool(token, "get_shopping_list")["items"]!!.jsonArray.size)

        // Freezer and plan
        val batch = mcp.tool(token, "add_to_storage", mapOf("recipeId" to id, "quantity" to 3))
        assertEquals("Freezer", batch["location"]!!.jsonPrimitive.content)
        val batchId = batch["storageItemId"]!!.jsonPrimitive.long
        val stored = mcp.tool(token, "list_storage", mapOf("location" to "freezer"))["locations"]!!.jsonArray
        assertEquals(1, stored.size)
        assertEquals(1, stored[0].jsonObject["items"]!!.jsonArray.size)

        val meal = mcp.tool(token, "plan_meal", mapOf("date" to "2026-12-24", "storageItemId" to batchId, "servings" to 2))
        assertEquals("Garlic pasta", meal["title"]!!.jsonPrimitive.content)
        mcp.tool(token, "plan_meal", mapOf("date" to "2026-12-25", "title" to "Christmas dinner"))
        val plan = mcp.tool(token, "get_meal_plan", mapOf("from" to "2026-12-24", "to" to "2026-12-25"))["meals"]!!.jsonArray
        assertEquals(listOf("Garlic pasta", "Christmas dinner"), plan.map { it.jsonObject["title"]!!.jsonPrimitive.content })
        mcp.tool(token, "remove_planned_meal", mapOf("mealId" to meal["mealId"]!!.jsonPrimitive.long))

        val left = mcp.tool(token, "use_from_storage", mapOf("storageItemId" to batchId, "quantity" to 2))
        assertEquals(1.0, left["left"]!!.jsonPrimitive.content.toDouble())

        // Mistakes come back as tool errors the model can read.
        val bad = mcp.rpc(token, "tools/call", mapOf("name" to "get_recipe", "arguments" to mapOf("recipeId" to 999))).json()
        val result = bad["result"]!!.jsonObject
        assertEquals("true", result["isError"].toString())
        assertEquals("Recipe not found", result["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun `tidy the ingredient library through the tools`() = lekkerTest {
        val joe = signedIn()
        val token = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Claude")).token
        val mcp = newClient()

        val recipe = mcp.tool(token, "create_recipe", mapOf(
            "name" to "Chicken traybake", "ingredients" to listOf("450 g / 1 lb chicken thigh", "2 onions"),
            "steps" to listOf("Roast the {{/ 1 lb chicken thigh}}."),
        ))
        val id = recipe["recipeId"]!!.jsonPrimitive.long
        suspend fun find(q: String) = mcp.tool(token, "list_ingredients", mapOf("query" to q))["ingredients"]!!.jsonArray.map { it.jsonObject }
        val junk = find("/ 1 lb").single()
        assertEquals(1, junk["usedIn"]!!.jsonPrimitive.int)

        // Fix the line, then the junk entry is unused and can go.
        mcp.tool(token, "update_recipe", mapOf("recipeId" to id, "ingredients" to listOf("450 g chicken thigh", "2 onions"),
            "steps" to listOf("Roast the {{chicken thigh}}.")))
        val unused = mcp.tool(token, "list_ingredients", mapOf("unusedOnly" to true))["ingredients"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf(junk["ingredientId"]), unused.map { it["ingredientId"] })
        mcp.tool(token, "delete_ingredient", mapOf("ingredientId" to junk["ingredientId"]!!.jsonPrimitive.long))
        assertTrue(find("/ 1 lb").isEmpty())

        // A used ingredient can't be deleted, only merged.
        val onion = find("onion").single()["ingredientId"]!!.jsonPrimitive.long
        val refused = mcp.rpc(token, "tools/call", mapOf("name" to "delete_ingredient", "arguments" to mapOf("ingredientId" to onion))).json()
        assertEquals("true", refused["result"]!!.jsonObject["isError"].toString())
        val chicken = find("chicken").single()["ingredientId"]!!.jsonPrimitive.long
        val merged = mcp.tool(token, "merge_ingredients", mapOf("ingredientId" to onion, "intoId" to chicken))
        assertEquals(1, merged["usedIn"]!!.jsonPrimitive.int)
        assertEquals("Roast the 450 g chicken thigh.", mcp.tool(token, "get_recipe", mapOf("recipeId" to id))["steps"]!!.jsonArray[0].jsonPrimitive.content)
    }

    @Test
    fun `a token only reaches its own household`() = lekkerTest {
        val joe = signedIn()
        joe.postJson<app.lekker.recipes.RecipeDetail>("/api/recipes", bolognese())
        // A second household of Joe's: a token made there can't see the first one's recipes.
        joe.postJson<app.lekker.auth.MeResponse>("/api/households", mapOf("name" to "Holiday cottage"))
        val token = joe.postJson<NewApiToken>("/api/tokens", mapOf("name" to "Claude")).token
        val found = newClient().tool(token, "search_recipes")
        assertEquals(0, found["count"]!!.jsonPrimitive.int)
        assertEquals(0, (found["recipes"] as JsonArray).size)
    }
}
