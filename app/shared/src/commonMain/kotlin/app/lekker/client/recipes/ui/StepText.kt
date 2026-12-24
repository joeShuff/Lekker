package app.lekker.client.recipes.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import app.lekker.client.ui.theme.link
import app.lekker.client.units.domain.formatQuantity
import app.lekker.recipes.RecipeIngredientDto

/** A piece of a step: plain text, or an ingredient whose amount scales with the recipe. */
sealed interface StepPart {
    data class Words(val text: String) : StepPart

    /** Without an [amount], it means all of the ingredient. */
    data class Ingredient(val id: Long, val amount: Double? = null, val unit: String? = null) : StepPart
}

/** How the server stores them: {{ingredient:12}} or {{ingredient:12|100|g}}. See StepLinks.kt in the backend. */
private val storedLink = Regex("""\{\{ingredient:(\d+)(?:\|([\d.]+)\|([^}]*))?\}\}""")

fun parseStep(text: String): List<StepPart> = buildList {
    var last = 0
    fun words(until: Int) {
        if (until > last) add(StepPart.Words(text.substring(last, until)))
    }
    for (m in storedLink.findAll(text)) {
        words(m.range.first)
        add(StepPart.Ingredient(m.groupValues[1].toLong(), m.groupValues[2].toDoubleOrNull(), m.groupValues[3].ifEmpty { null }))
        last = m.range.last + 1
    }
    words(text.length)
}

/** "2 onions" but "200g onion". */
fun RecipeIngredientDto.nameFor(amount: Double?, unit: String?): String =
    pluralName?.takeIf { amount != null && amount > 1 && (unit == null || unit == "pc") } ?: name

private val markdown = Regex("""\*\*(.+?)\*\*|__(.+?)__|\*(.+?)\*|\[([^\]]+)\]\((https?://[^)\s]+)\)""")

/** Adds the bits of Markdown that recipes use: **bold**, *italic* and links. [plain] adds the text that isn't a link. */
fun AnnotatedString.Builder.appendRichText(text: String, colours: ColorScheme, plain: AnnotatedString.Builder.(String) -> Unit = { append(it) }) {
    var last = 0
    for (m in markdown.findAll(text)) {
        if (m.range.first > last) plain(text.substring(last, m.range.first))
        val (bold, alsoBold, italic, label, url) = m.destructured
        when {
            url.isNotEmpty() -> {
                val style = SpanStyle(color = colours.link, textDecoration = TextDecoration.Underline)
                withLink(LinkAnnotation.Url(url, TextLinkStyles(style))) { append(label) }
            }
            italic.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { plain(italic) }
            else -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { plain(bold + alsoBold) }
        }
        last = m.range.last + 1
    }
    if (last < text.length) plain(text.substring(last))
}

/** A step with its ingredients filled in, for [scale] times what the recipe serves. */
fun stepText(text: String, ingredients: List<RecipeIngredientDto>, system: String, scale: Double, colours: ColorScheme): AnnotatedString =
    buildAnnotatedString {
        for (part in parseStep(text)) {
            when (part) {
                is StepPart.Words -> appendRichText(part.text, colours)
                is StepPart.Ingredient -> withStyle(
                    SpanStyle(color = colours.link, background = colours.primaryContainer, fontWeight = FontWeight.Medium),
                ) { append(ingredientText(part, ingredients, system, scale)) }
            }
        }
    }

private fun ingredientText(part: StepPart.Ingredient, ingredients: List<RecipeIngredientDto>, system: String, scale: Double): String {
    val line = ingredients.find { it.ingredientId == part.id }
    val (amount, unit) = if (part.amount != null) part.amount to part.unit else line?.amount to line?.unit
    val name = line?.nameFor(amount?.times(scale), unit).orEmpty()
    return listOf(formatQuantity(amount, unit, system, scale), name).filter { it.isNotEmpty() }.joinToString(" ")
}
