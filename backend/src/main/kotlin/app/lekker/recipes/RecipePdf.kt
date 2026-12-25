package app.lekker.recipes

import app.lekker.photos.openImage
import app.lekker.units.formatQuantity
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder
import org.jsoup.helper.W3CDom
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/** A recipe as a PDF, and what to call the file. */
class RecipePdfFile(val name: String, val bytes: ByteArray)

/**
 * Lays a recipe out on A4 for printing or sharing, with every amount scaled to [servings] and shown
 * in the household's [unitSystem], as on the recipe page. [photos] are the files of its photos by id.
 */
class RecipePdf(
    private val recipe: RecipeDetail,
    private val servings: Int,
    private val unitSystem: String,
    private val photos: Map<Long, File>,
) {
    private val scale = servings.toDouble() / recipe.servings
    private val lines = recipe.ingredients.associateBy { it.ingredientId }

    fun render(): ByteArray {
        val out = ByteArrayOutputStream()
        PdfRendererBuilder()
            .useFont({ font("Fraunces_600SemiBold") }, "Fraunces", 600, FontStyle.NORMAL, true)
            .useFont({ font("Inter_400Regular") }, "Inter", 400, FontStyle.NORMAL, true)
            .useFont({ font("Inter_400Regular_Italic") }, "Inter", 400, FontStyle.ITALIC, true)
            .useFont({ font("Inter_600SemiBold") }, "Inter", 600, FontStyle.NORMAL, true)
            // Emoji aren't in the fonts, so they're left out rather than printed as "#".
            .useReplacementText("")
            .withW3cDocument(W3CDom().fromJsoup(html()), null)
            .toStream(out)
            .run()
        return out.toByteArray()
    }

    private fun font(name: String) = checkNotNull(javaClass.getResourceAsStream("/fonts/$name.ttf")) { "Missing font $name" }

    /** The page. Recipe text only goes in through `text()`, so it's always escaped. */
    internal fun html(): Document {
        val doc = Document.createShell("")
        doc.title(recipe.name)
        doc.head().appendElement("style").appendText(CSS)
        val body = doc.body()

        body.appendElement("div").addClass("banner").appendElement("table").appendElement("tbody").appendElement("tr").banner()

        val table = body.appendElement("table").addClass("columns")
        val columns = table.appendElement("tbody").appendElement("tr")
        if (recipe.ingredients.isNotEmpty()) columns.appendElement("td").addClass("ingredients").ingredients()
        if (recipe.steps.isNotEmpty()) columns.appendElement("td").addClass("method").method()
        if (columns.childrenSize() == 0) table.remove()

        recipe.notes?.let {
            val notes = body.appendElement("div").addClass("notes")
            notes.appendElement("h2").text("Notes")
            notes.appendElement("p").richText(it)
        }
        recipe.sourceUrl?.let { url ->
            val source = body.appendElement("p").addClass("source").appendText("Original recipe: ")
            if (url.startsWith("http://") || url.startsWith("https://")) source.appendElement("a").attr("href", url).text(url) else source.appendText(url)
        }
        return doc
    }

    /** The coloured band across the top: the recipe's name and times, beside its photo or the Lekker bowl. */
    private fun Element.banner() {
        val title = appendElement("td").addClass("title")
        title.appendElement("h1").text(recipe.name)
        recipe.description?.let { title.appendElement("p").addClass("description").richText(it) }
        val facts = listOfNotNull(
            "Serves $servings",
            recipe.prepMinutes?.takeIf { it > 0 }?.let { "Prep ${minutes(it)}" },
            recipe.cookMinutes?.takeIf { it > 0 }?.let { "Cook ${minutes(it)}" },
            recipe.totalMinutes?.takeIf { it > 0 }?.let { "Total ${minutes(it)}" },
        )
        val line = title.appendElement("p").addClass("facts")
        facts.forEachIndexed { i, fact ->
            if (i > 0) line.appendText("  ·  ")
            line.appendElement("span").text(fact)
        }

        val photo = recipe.photoIds.firstOrNull()?.let { photoData(it, width = 1200, height = 900) }
        if (photo != null) {
            // A background fills the cell however tall the name and description make it.
            appendElement("td").addClass("cover").attr("style", "background-image: url('$photo')")
        } else {
            appendElement("td").addClass("mark").appendElement("img").attr("src", dataUri("image/png", MARK))
        }
    }

    private fun Element.ingredients() {
        appendElement("h2").text("Ingredients")
        for ((section, items) in recipe.ingredients.groupBy { it.section }) {
            section?.let { appendElement("h3").text(it) }
            val rows = appendElement("table").appendElement("tbody")
            for (line in items) {
                val row = rows.appendElement("tr")
                val amount = line.amount?.times(scale)
                row.appendElement("td").addClass("amount").text(formatQuantity(amount, line.unit, unitSystem))
                val name = row.appendElement("td").text(line.nameFor(amount, line.unit))
                val extra = listOfNotNull(line.note?.let { ", $it" }, " (optional)".takeIf { line.optional }).joinToString("")
                if (extra.isNotEmpty()) name.appendElement("span").addClass("quiet").text(extra)
            }
        }
    }

    private fun Element.method() {
        appendElement("h2").text("Method")
        recipe.steps.forEachIndexed { i, step ->
            val box = appendElement("div").addClass("step")
            box.appendElement("div").addClass("number").text("${i + 1}")
            val text = box.appendElement("div").addClass("text")
            text.stepText(step.text)
            step.minutes?.takeIf { it > 0 }?.let { text.appendElement("span").addClass("quiet").text(" (${minutes(it)})") }
            step.photoId?.let { text.photo(it, width = 800, height = 450) }
        }
    }

    /** A step with its ingredient links written out as scaled amounts. */
    private fun Element.stepText(text: String) {
        var last = 0
        for (m in StepLinks.storedLink.findAll(text)) {
            richText(text.substring(last, m.range.first))
            val line = lines[m.groupValues[1].toLong()]
            val part = m.groupValues[2].toDoubleOrNull()
            val amount = (part ?: line?.amount)?.times(scale)
            val unit = if (part != null) m.groupValues[3].ifBlank { null } else line?.unit
            val written = listOf(formatQuantity(amount, unit, unitSystem), line?.nameFor(amount, unit).orEmpty())
            appendElement("strong").text(written.filter { it.isNotEmpty() }.joinToString(" "))
            last = m.range.last + 1
        }
        richText(text.substring(last))
    }

    /** The bits of Markdown that recipes use: bold, italic, links and line breaks. Mirrors RichText.tsx. */
    private fun Element.richText(text: String) {
        text.split("\n").forEachIndexed { i, line ->
            if (i > 0) appendElement("br")
            var last = 0
            for (m in markdown.findAll(line)) {
                appendText(line.substring(last, m.range.first))
                val (bold, alsoBold, italic, label, url) = m.destructured
                when {
                    url.isNotEmpty() -> appendElement("a").attr("href", url).text(label)
                    italic.isNotEmpty() -> appendElement("em").text(italic)
                    else -> appendElement("strong").text(bold + alsoBold)
                }
                last = m.range.last + 1
            }
            appendText(line.substring(last))
        }
    }

    private fun Element.photo(id: Long, width: Int, height: Int) {
        photoData(id, width, height)?.let { appendElement("img").attr("src", it) }
    }

    /** A photo cropped to a shape, or null if its file is missing or in a format Java can't read, such as HEIC. */
    private fun photoData(id: Long, width: Int, height: Int): String? {
        val image = photos[id]?.let { runCatching { openImage(it.readBytes())?.image }.getOrNull() } ?: return null
        return dataUri("image/jpeg", ByteArrayOutputStream().also { ImageIO.write(crop(image, width, height), "jpg", it) }.toByteArray())
    }

    private fun dataUri(type: String, bytes: ByteArray) = "data:$type;base64," + Base64.getEncoder().encodeToString(bytes)

    private companion object {
        /** The bowl from frontend/public/icon.svg without its tile, to sit on the banner. */
        val MARK = checkNotNull(RecipePdf::class.java.getResourceAsStream("/pdf/mark.png")) { "Missing pdf/mark.png" }.use { it.readBytes() }

        val markdown = Regex("""\*\*(.+?)\*\*|__(.+?)__|\*(.+?)\*|\[([^\[\]]{1,500})]\((https?://[^)\s]{1,2000})\)""")

        /** The middle of the photo in this shape, no bigger than it was. */
        fun crop(src: BufferedImage, width: Int, height: Int): BufferedImage {
            val fill = maxOf(width.toDouble() / src.width, height.toDouble() / src.height)
            val shrink = maxOf(1.0, fill)
            val out = BufferedImage((width / shrink).roundToInt().coerceAtLeast(1), (height / shrink).roundToInt().coerceAtLeast(1), BufferedImage.TYPE_INT_RGB)
            val w = (src.width * fill / shrink).roundToInt()
            val h = (src.height * fill / shrink).roundToInt()
            val g = out.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(src, (out.width - w) / 2, (out.height - h) / 2, w, h, null)
            g.dispose()
            return out
        }

        fun minutes(min: Int): String = when {
            min < 60 -> "$min min"
            min % 60 == 0 -> "${min / 60} h"
            else -> "${min / 60} h ${min % 60} min"
        }

        /** "2 onions" but "200g onion". */
        fun RecipeIngredientDto.nameFor(amount: Double?, unit: String?): String =
            pluralName?.takeIf { amount != null && amount > 1 && (unit == null || unit == "pc") } ?: name

        /** Colours are from BRANDING.md. */
        // The page has no side margins, so the banner can reach the edges. The body makes them instead.
        val CSS = """
            @page { size: A4; margin: 16mm 0 18mm;
              @bottom-left { content: "lekker"; padding-left: 16mm; font-family: Fraunces; font-weight: 600; font-size: 11pt; color: #B8431B; }
              @bottom-right { content: "Page " counter(page) " of " counter(pages); padding-right: 16mm; font-family: Inter; font-size: 8pt; color: #78716c; } }
            body { margin: 0 16mm; font-family: Inter; font-size: 10pt; line-height: 1.45; color: #2B2118; word-wrap: break-word; }
            h1, h2 { font-family: Fraunces; font-weight: 600; margin: 0; page-break-after: avoid; }
            @page:first { margin-top: 0; }
            .banner { margin: 0 -16mm; border-bottom: 1.5mm solid #F2B43C; background-color: #B8431B; color: #FBF6EE; }
            .banner td { height: 62mm; vertical-align: middle; }
            .banner .title { padding: 9mm 9mm 9mm 16mm; }
            .banner .cover { width: 82mm; background-size: cover; background-position: center; }
            .banner .mark { width: 40mm; padding-right: 16mm; }
            .banner a { color: #FBF6EE; }
            h1 { font-size: 25pt; line-height: 1.15; }
            h2 { font-size: 15pt; color: #B8431B; margin-bottom: 2mm; }
            h3 { font-size: 10pt; font-weight: 600; color: #78716c; margin: 3mm 0 1mm; page-break-after: avoid; }
            p { margin: 0; }
            strong { font-weight: 600; }
            a { color: #9C3714; }
            img { display: block; width: 100%; }
            .description { margin-top: 2.5mm; }
            .facts { margin-top: 3.5mm; font-weight: 600; white-space: pre-wrap; }
            .facts span { white-space: nowrap; }
            .quiet { color: #78716c; }
            table { width: 100%; border-collapse: collapse; }
            td { padding: 0; vertical-align: top; }
            .columns { margin-top: 8mm; table-layout: fixed; }
            .ingredients { width: 64mm; padding-right: 8mm; }
            .ingredients tr { page-break-inside: avoid; }
            .ingredients td { padding: 0.8mm 0; }
            .ingredients td.amount { width: 17mm; padding-right: 3mm; font-weight: 600; text-align: right; }
            .step { position: relative; margin-bottom: 3.5mm; padding-left: 9mm; page-break-inside: avoid; }
            .number { position: absolute; left: 0; top: 0; font-family: Fraunces; font-weight: 600; font-size: 14pt; line-height: 1; color: #B8431B; }
            .step img { width: 60mm; margin-top: 2mm; }
            .notes { margin-top: 4mm; }
            .source { margin-top: 5mm; font-size: 8pt; color: #78716c; }
        """.trimIndent()
    }
}
