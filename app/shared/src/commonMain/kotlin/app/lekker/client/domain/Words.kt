package app.lekker.client.domain

/** "eggs", "eggs and ham", "eggs, ham and 3 more". */
fun joinNames(names: List<String>, max: Int = names.size): String {
    val shown = if (names.size > max) names.take(max - 1) + "${names.size - max + 1} more" else names
    return if (shown.size < 2) shown.joinToString() else "${shown.dropLast(1).joinToString()} and ${shown.last()}"
}
