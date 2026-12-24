package app.lekker.client

import app.lekker.client.data.parseServerAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerAddressTest {
    @Test
    fun tidiesWhatPeopleType() {
        assertEquals("https://lekker.example.com", parseServerAddress(" lekker.example.com/ "))
        assertEquals("https://lekker.example.com", parseServerAddress("https://lekker.example.com:443"))
        assertEquals("http://192.168.1.5:8080", parseServerAddress("http://192.168.1.5:8080/"))
        assertEquals("https://nas:8443", parseServerAddress("nas:8443"))
        assertEquals("https://example.com/lekker", parseServerAddress("https://example.com/lekker/?invite=ABC"))
    }

    @Test
    fun refusesWhatCannotBeAServer() {
        listOf("", "  ", "my server", "ftp://lekker.example.com", "https://").forEach {
            assertNull(parseServerAddress(it), it)
        }
    }
}
