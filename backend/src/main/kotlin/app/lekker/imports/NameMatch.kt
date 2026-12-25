package app.lekker.imports

import app.lekker.core.MAX_NAME

/**
 * Finds the recipe whose name is closest to [name], for names that differ by a letter or two
 * ("Goujons" and "Goujon", "&" and "and"). Null when nothing is close, or when one has the same
 * name, since that's matched already.
 */
fun closeName(name: String, recipes: List<RecipeRef>): RecipeRef? {
    val key = normalise(name)
    if (key.isEmpty() || name.length > MAX_NAME) return null
    return recipes
        .filter { it.name.length <= MAX_NAME && !it.name.trim().equals(name.trim(), ignoreCase = true) }
        .map { it to similarity(key, normalise(it.name)) }
        .filter { (_, score) -> score >= MIN_SIMILARITY }
        .maxByOrNull { (_, score) -> score }
        ?.first
}

private const val MIN_SIMILARITY = 0.85

/** Lower case, "and" for "&", letters and digits only, each word without a plural s. */
internal fun normalise(name: String): String =
    name.lowercase().replace("&", " and ")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        .joinToString(" ") { if (it.length > 3 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }

/** 1 for the same text, falling towards 0 the more letters must change. */
internal fun similarity(a: String, b: String): Double {
    if (a == b) return 1.0
    val longest = maxOf(a.length, b.length)
    // Can't be close enough: skip the work.
    if (kotlin.math.abs(a.length - b.length) > longest * (1 - MIN_SIMILARITY)) return 0.0
    var prev = IntArray(b.length + 1) { it }
    var cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        for (j in 1..b.length) {
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        prev = cur.also { cur = prev }
    }
    return 1.0 - prev[b.length].toDouble() / longest
}
