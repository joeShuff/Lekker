package app.lekker.client

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Screens and the server only meet in the domain, so either side can change without the other. */
class LayersTest {
    private val app = "app.lekker.client"

    /** What each file of a layer imports, by where it is. A layer is a package, of a feature or of the whole app. */
    private fun imports(layer: String): Map<String, List<String>> = File("src").listFiles { it.name.endsWith("Main") }!!
        .flatMap { it.walk().filter { file -> file.extension == "kt" } }
        .filter { "/client/(\\w+/)?$layer/".toRegex() in it.invariantSeparatorsPath }
        .associate { file -> file.path to file.readLines().filter { it.startsWith("import ") }.map { it.removePrefix("import ") } }
        .also { assertTrue(it.isNotEmpty(), "Nothing in $layer") }

    private fun check(layer: String, allowed: (String) -> Boolean) {
        val wrong = imports(layer).mapValues { (_, all) -> all.filterNot(allowed) }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap(), wrong)
    }

    private fun isLayer(import: String, layer: String) = "$app\\.(\\w+\\.)?$layer\\..+".toRegex().matches(import)

    @Test
    fun domainIsPlainKotlin() = check("domain") { import ->
        when {
            import.startsWith("$app.") -> isLayer(import, "domain")
            // The API's classes, and a file someone picked on their phone.
            else -> listOf("app.lekker.", "kotlin.", "kotlinx.", "io.github.vinceglb.filekit.PlatformFile").any(import::startsWith)
        }
    }

    @Test
    fun dataKnowsNothingOfScreens() = check("data") { import ->
        !isLayer(import, "ui") && (!import.startsWith("androidx.compose.") || import.startsWith("androidx.compose.runtime."))
    }

    @Test
    fun screensOnlyKnowTheDomain() = check("ui") { import ->
        !isLayer(import, "data") && !import.startsWith("io.ktor.") && !import.startsWith("com.russhwolf.")
    }
}
