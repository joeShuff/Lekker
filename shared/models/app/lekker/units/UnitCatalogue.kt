package app.lekker.units

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class UnitDef(
    val code: String,
    /** Units with the same dimension can be converted into each other. */
    val dimension: String,
    /** Multiply by this to get grams, millilitres or a count. */
    val toBase: Double,
    /** metric, imperial, us, spoon or neutral. */
    val system: String,
    val singular: String,
    val plural: String,
    val aliases: List<String> = emptyList(),
)

/** An amount in the base unit of its dimension (g, ml, or a count). */
data class BaseAmount(val dimension: String, val value: Double)

/** Every unit Lekker knows, read from the text of shared/units.json. */
class UnitCatalogue(unitsJson: String) {
    val all: List<UnitDef> = Json.decodeFromString(unitsJson)
    private val byCode = all.associateBy { it.code }

    // Case matters for a few aliases ("T" is a tablespoon, "t" a teaspoon), so look up exact first.
    private val exact = buildMap<String, UnitDef> {
        all.forEach { u -> (u.aliases + u.code + u.singular + u.plural).filter { it.isNotBlank() }.forEach { if (it !in this) put(it, u) } }
    }
    private val lower = buildMap<String, UnitDef> {
        all.forEach { u ->
            (u.aliases + u.code + u.singular + u.plural).filter { it.isNotBlank() && it != "T" }
                .map { it.lowercase() }.forEach { if (it !in this) put(it, u) }
        }
    }

    /** All spellings, longest first, so "fl oz" wins over "fl". */
    val spellings: List<String> = (exact.keys + lower.keys).distinct().sortedByDescending { it.length }

    operator fun get(code: String?): UnitDef? = code?.let { byCode[it] }

    fun isValid(code: String?) = code == null || code in byCode

    /** Finds a unit by any of its spellings, e.g. "Tablespoons" or "g". */
    fun lookup(text: String): UnitDef? {
        val t = text.trim().trimEnd('.')
        return exact[t] ?: lower[t.lowercase()]
    }

    fun toBase(amount: Double, code: String?): BaseAmount {
        val u = get(code) ?: get("pc")!!
        return BaseAmount(u.dimension, amount * u.toBase)
    }

    /** Converts between two units of the same dimension, or returns null. */
    fun convert(amount: Double, from: String?, to: String?): Double? {
        val a = get(from ?: "pc") ?: return null
        val b = get(to ?: "pc") ?: return null
        if (a.dimension != b.dimension) return null
        return amount * a.toBase / b.toBase
    }
}
