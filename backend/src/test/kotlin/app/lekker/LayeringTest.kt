package app.lekker

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Keeps the database behind the services, so routes and MCP tools never depend on it. */
class LayeringTest {
    private val sources = File("src/main/kotlin/app/lekker").walk().filter { it.extension == "kt" }.toList()

    @Test
    fun `only services open transactions`() {
        val offenders = sources
            .filter { "import app.lekker.core.db\n" in it.readText() && !it.name.endsWith("Service.kt") }
            .map { it.name }
        assertEquals(emptyList(), offenders)
    }

    @Test
    fun `routes and MCP tools don't touch the database`() {
        val offenders = sources
            .filter { it.name.endsWith("Routes.kt") || it.parentFile.name == "mcp" }
            .filter { f -> f.readText().let { "org.jetbrains.exposed" in it || "JdbcTransaction" in it } }
            .map { it.name }
        assertEquals(emptyList(), offenders)
    }

    @Test
    fun `import plugins don't touch the database`() {
        val offenders = sources
            .filter { "/imports/providers/" in it.path }
            .filter { f -> f.readText().let { "org.jetbrains.exposed" in it || "import app.lekker.core.db" in it } }
            .map { it.name }
        assertEquals(emptyList(), offenders)
    }
}
