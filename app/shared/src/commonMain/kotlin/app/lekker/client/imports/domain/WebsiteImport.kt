package app.lekker.client.imports.domain

/** What the server calls its import from a link, to open it without going through the list. */
object WebsiteImport {
    const val PROVIDER = "website"
    const val ACTION = "link"

    /** The field for the link. */
    const val LINK = "url"
}

private val link = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

/** The first link in [text]. Apps often share a page as its title, or a sentence, with the link somewhere in it. */
fun linkIn(text: String): String? = link.find(text)?.value?.trimEnd('.', ',', ';', ':', '!', '?', '\'', '”', '’')?.let {
    // A bracket only belongs to the link if it was opened in it.
    if (it.endsWith(')') && '(' !in it) it.trimEnd(')') else it
}
