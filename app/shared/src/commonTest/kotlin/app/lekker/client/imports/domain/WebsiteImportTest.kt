package app.lekker.client.imports.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebsiteImportTest {
    @Test
    fun findsTheLinkInWhatWasShared() {
        val link = "https://recipes.test/pie?a=1&b=2#method"
        assertEquals(link, linkIn(link))
        assertEquals(link, linkIn("Leek pie\n$link"))
        assertEquals(link, linkIn("Try this: $link. It's good!"))
        assertEquals(link, linkIn("Leek pie ($link)"))
        assertEquals("https://recipes.test/pie_(leek)", linkIn("https://recipes.test/pie_(leek)"))
        assertEquals("HTTP://recipes.test", linkIn("HTTP://recipes.test"))
        assertNull(linkIn("Leek pie"))
    }
}
