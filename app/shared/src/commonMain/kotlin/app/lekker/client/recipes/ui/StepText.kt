package app.lekker.client.recipes.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_timer
import app.lekker.client.timers.domain.Duration
import app.lekker.client.timers.domain.findDurations
import app.lekker.client.ui.theme.link
import app.lekker.client.units.domain.formatQuantity
import app.lekker.recipes.RecipeIngredientDto
import org.jetbrains.compose.resources.painterResource

/** A piece of a step: plain text, or an ingredient whose amount scales with the recipe. */
sealed interface StepPart {
    data class Words(val text: String) : StepPart

    /** Without an [amount], it means all of the ingredient. */
    data class Ingredient(val id: Long, val amount: Double? = null, val unit: String? = null) : StepPart
}

/** How the server stores them: {{ingredient:12}} or {{ingredient:12|100|g}}. See StepLinks.kt in the backend. Never runs past the next link, so long text stays quick. */
internal val storedLink = Regex("""\{\{ingredient:(\d{1,18})(?:\|([\d.]{1,30})\|([^{}]*))?\}\}""")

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

private val markdown = Regex("""\*\*(.+?)\*\*|__(.+?)__|\*(.+?)\*|\[([^\[\]]{1,500})\]\((https?://[^)\s]{1,2000})\)""")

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

/** Stands for the picture in front of a time in a step. Give the Text [timeIcon] to draw it. */
private const val TIME_ICON = "time"

val timeIcon = mapOf(
    TIME_ICON to InlineTextContent(Placeholder(1.15.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
        Icon(painterResource(Res.drawable.ic_timer), null, Modifier.fillMaxSize())
    },
)

/** What a time that starts a timer looks like. */
val ColorScheme.timeBackground: Color get() = tertiary.copy(alpha = 0.25f)

private fun AnnotatedString.Builder.appendWithTimes(text: String, colours: ColorScheme, onTime: (Duration) -> Unit) {
    var last = 0
    for (time in findDurations(text)) {
        append(text.substring(last, time.index))
        val style = SpanStyle(background = colours.timeBackground, fontWeight = FontWeight.Medium)
        withLink(LinkAnnotation.Clickable("time", TextLinkStyles(style)) { onTime(time) }) {
            appendInlineContent(TIME_ICON, " ")
            append(time.text)
        }
        last = time.index + time.text.length
    }
    append(text.substring(last))
}

/** A step with its ingredients filled in, for [scale] times what the recipe serves. Tapping a time in it calls [onTime]. */
fun stepText(
    text: String,
    ingredients: List<RecipeIngredientDto>,
    system: String,
    scale: Double,
    colours: ColorScheme,
    onTime: (Duration) -> Unit,
): AnnotatedString =
    buildAnnotatedString {
        for (part in parseStep(text)) {
            when (part) {
                is StepPart.Words -> appendRichText(part.text, colours) { appendWithTimes(it, colours, onTime) }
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

/** The start of a step as plain text, to say what a timer is for. */
fun stepSummary(text: String, ingredients: List<RecipeIngredientDto>): String =
    parseStep(text).joinToString("") { part ->
        when (part) {
            is StepPart.Words -> part.text
            is StepPart.Ingredient -> ingredients.find { it.ingredientId == part.id }?.name.orEmpty()
        }
    }
        .take(1000)
        .replace(markdownLink, "$1")
        .replace(emphasis, "")
        .replace(spaces, " ")
        .trim()
        .take(120)

private val markdownLink = Regex("""\[([^\[\]]+)\]\([^)]*\)""")
private val emphasis = Regex("""\*|__""")
private val spaces = Regex("""\s+""")
