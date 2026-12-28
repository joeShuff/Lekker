package app.lekker.mcp

import app.lekker.auth.Ctx
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class ToolArgumentError(message: String) : RuntimeException(message)

class McpTool(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: JsonObject,
    /** Only reads. */
    val readOnly: Boolean = false,
    /** Removes or uses up something. */
    val destructive: Boolean = false,
    val run: suspend (Ctx, JsonObject) -> JsonElement,
) {
    fun describe() = buildJsonObject {
        put("name", name)
        put("title", title)
        put("description", description)
        put("inputSchema", inputSchema)
        putJsonObject("annotations") {
            put("title", title)
            put("readOnlyHint", readOnly)
            if (!readOnly) put("destructiveHint", destructive)
            put("openWorldHint", false)
        }
    }
}

// Tiny JSON Schema builders.

fun schema(vararg props: Pair<String, JsonObject>, required: List<String> = emptyList()) = buildJsonObject {
    put("type", "object")
    put("properties", JsonObject(props.toMap()))
    if (required.isNotEmpty()) put("required", JsonArray(required.map { JsonPrimitive(it) }))
    put("additionalProperties", false)
}

private fun prop(type: String, description: String, extra: Map<String, JsonElement> = emptyMap()) =
    JsonObject(mapOf("type" to JsonPrimitive(type), "description" to JsonPrimitive(description)) + extra)

fun str(description: String) = prop("string", description)
fun int(description: String) = prop("integer", description)
fun num(description: String) = prop("number", description)
fun bool(description: String) = prop("boolean", description)
fun oneOf(values: List<String>, description: String) =
    prop("string", description, mapOf("enum" to JsonArray(values.map { JsonPrimitive(it) })))
fun listOfItems(items: JsonObject, description: String) = prop("array", description, mapOf("items" to items))
fun strings(description: String) = listOfItems(JsonObject(mapOf("type" to JsonPrimitive("string"))), description)
fun ids(description: String) = listOfItems(JsonObject(mapOf("type" to JsonPrimitive("integer"))), description)

// Argument readers. Wrong types become a tool error the model can read and fix.

private fun JsonObject.value(key: String): JsonElement? = this[key]?.takeIf { it !is JsonNull }

fun JsonObject.optString(key: String): String? = value(key)?.let {
    (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw ToolArgumentError("$key should be a string")
}?.trim()?.ifEmpty { null }

fun JsonObject.string(key: String): String = optString(key) ?: throw ToolArgumentError("$key is required")

fun JsonObject.optLong(key: String): Long? = value(key)?.let {
    (it as? JsonPrimitive)?.longOrNull ?: (it as? JsonPrimitive)?.doubleOrNull?.takeIf { d -> d % 1.0 == 0.0 }?.toLong()
        ?: throw ToolArgumentError("$key should be a whole number")
}

fun JsonObject.long(key: String): Long = optLong(key) ?: throw ToolArgumentError("$key is required")

fun JsonObject.optInt(key: String): Int? = optLong(key)?.let {
    if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else throw ToolArgumentError("$key is too big")
}

fun JsonObject.optDouble(key: String): Double? = value(key)?.let {
    (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.doubleOrNull ?: throw ToolArgumentError("$key should be a number")
}

fun JsonObject.optBool(key: String): Boolean? = value(key)?.let {
    (it as? JsonPrimitive)?.booleanOrNull ?: throw ToolArgumentError("$key should be true or false")
}

fun JsonObject.optArray(key: String): JsonArray? = value(key)?.let { it as? JsonArray ?: throw ToolArgumentError("$key should be a list") }

fun JsonObject.optStrings(key: String): List<String>? = optArray(key)?.map {
    (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw ToolArgumentError("$key should be a list of strings")
}

fun JsonObject.longs(key: String): List<Long> = (optArray(key) ?: throw ToolArgumentError("$key is required")).map {
    (it as? JsonPrimitive)?.longOrNull ?: throw ToolArgumentError("$key should be a list of ids")
}
