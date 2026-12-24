package app.lekker.client.units.domain

import app.lekker.units.UnitCatalogue
import app.lekker.units.UnitDef
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong

val Units = UnitCatalogue(UNITS_JSON)

/** Units offered in pickers, roughly most-used first. The same ones as the web app. */
val commonUnits: List<UnitDef> =
    listOf("g", "kg", "ml", "l", "tsp", "tbsp", "pc", "clove", "can", "pack", "pinch", "bunch", "handful", "slice", "jar", "cup", "oz", "lb", "floz", "pint")
        .mapNotNull { Units[it] }

/** How a unit is named in a picker. */
val UnitDef.label: String
    get() = when (code) {
        "pc" -> "pieces"
        "usfloz" -> "fl oz (US)"
        else -> plural.ifEmpty { code }
    }

/** A unit to use while the amount is less than [below]. */
private class Step(val code: String, val below: Double = Double.POSITIVE_INFINITY)

private val ladders = mapOf(
    "metric" to mapOf(
        "mass" to listOf(Step("g", 1000.0), Step("kg")),
        "volume" to listOf(Step("ml", 1000.0), Step("l")),
    ),
    "imperial" to mapOf(
        "mass" to listOf(Step("oz", 16.0), Step("lb")),
        "volume" to listOf(Step("floz", 20.0), Step("pint")),
    ),
    "us" to mapOf(
        "mass" to listOf(Step("oz", 16.0), Step("lb")),
        "volume" to listOf(Step("usfloz", 8.0), Step("cup", 16.0), Step("quart")),
    ),
)

private fun UnitDef.fits(system: String) =
    this.system == "neutral" || this.system == "spoon" || this.system == system ||
        // The US shares ounces and pounds with the UK.
        (system == "us" && this.system == "imperial" && dimension == "mass")

/** Converts to the household's unit system. Spoons, counts and matching units stay as written. */
private fun convert(amount: Double, unit: UnitDef, system: String): Pair<Double, UnitDef> {
    if (unit.fits(system)) return amount to unit
    val ladder = ladders[system]?.get(unit.dimension) ?: return amount to unit
    for (step in ladder) {
        val target = Units[step.code] ?: continue
        val value = amount * unit.toBase / target.toBase
        if (value < step.below) return value to target
    }
    return amount to unit
}

private val fractions = listOf(1 / 8.0 to "⅛", 1 / 4.0 to "¼", 1 / 3.0 to "⅓", 1 / 2.0 to "½", 2 / 3.0 to "⅔", 3 / 4.0 to "¾")

/** A number for people: fractions for spoons and counts, sensible rounding for weights. */
fun formatNumber(n: Double, useFractions: Boolean): String {
    if (useFractions && n < 20) {
        val whole = floor(n).toInt()
        val rest = n - whole
        if (rest < 0.04) return whole.toString()
        if (rest > 0.96) return (whole + 1).toString()
        fractions.find { (value) -> abs(rest - value) < 0.04 }?.let { (_, glyph) -> return if (whole > 0) "$whole$glyph" else glyph }
    }
    val scale = 10.0.pow(if (n >= 100) 0 else if (n >= 10) 1 else 2)
    val rounded = (n * scale).roundToLong() / scale
    return if (rounded == floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

/** "500g", "2 cloves", "½ tsp" or "3", in the household's unit system. Empty without an amount. */
fun formatQuantity(amount: Double?, unitCode: String?, system: String, scale: Double = 1.0): String {
    if (amount == null) return ""
    val unit = Units[unitCode] ?: return formatNumber(amount * scale, useFractions = true)
    val (value, shown) = convert(amount * scale, unit, system)
    val number = formatNumber(value, useFractions = shown.system == "neutral" || shown.system == "spoon" || shown.code == "cup")
    val label = if (value > 1) shown.plural else shown.singular
    return when {
        label.isEmpty() -> number
        shown.system == "metric" -> number + label
        else -> "$number $label"
    }
}

/** A number as someone would type it: "2" or "1.5". */
fun Double.editable(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

/** What someone typed as an amount, with a full stop or a comma. */
fun parseAmount(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
