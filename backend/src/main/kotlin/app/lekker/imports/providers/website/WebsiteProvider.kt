package app.lekker.imports.providers.website

import app.lekker.imports.ImportAction
import app.lekker.imports.ImportField
import app.lekker.imports.ImportInput
import app.lekker.imports.ImportProvider
import app.lekker.imports.ImportSink
import app.lekker.imports.PhotoData
import app.lekker.imports.RecipeDraft
import app.lekker.imports.SafeHttp
import app.lekker.imports.TextKind
import app.lekker.imports.requiredText
import java.net.URI

/** Recipe web pages: most sites embed the recipe as schema.org JSON-LD. */
object WebsiteProvider : ImportProvider {
    override val id = "website"
    override val name = "Website"
    override val description = "Copy a recipe from a web page, such as BBC Good Food, Delicious or a blog."
    override val icon = "link"
    override val actions = listOf<ImportAction>(FromLink)

    object FromLink : ImportAction {
        override val id = "link"
        override val name = "From a link"
        override val description = "Paste a link to a recipe page. Most recipe sites work."
        override val previewable = false
        override val fields = listOf<ImportField>(
            ImportField.Text("url", "Recipe link", required = true, kind = TextKind.URL, placeholder = "https://…"),
        )

        override suspend fun run(input: ImportInput, out: ImportSink) {
            val url = input.requiredText("url", "Recipe link")
            out.progress("Reading the page", 0, 1)
            val scraped = JsonLdRecipe.scrape(url)
            val photo = scraped.imageUrl?.let { img ->
                runCatching {
                    val (bytes, type) = SafeHttp.fetch(SafeHttp.checkUrl(URI(img).toString()), 15 * 1024 * 1024)
                    PhotoData(bytes, type)
                }.getOrNull()
            }
            out.recipe(RecipeDraft(externalId = scraped.input.sourceUrl ?: url, recipe = scraped.input, photo = photo))
            out.progress("Reading the page", 1, 1)
        }
    }
}
