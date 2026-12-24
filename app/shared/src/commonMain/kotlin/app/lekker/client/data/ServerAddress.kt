package app.lekker.client.data

import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl

/**
 * Tidies what someone typed into the address of a Lekker server, like `https://lekker.example.com`, or null if it
 * can't be one. Without a scheme it means https: plain http sends the password unprotected, so it has to be typed.
 */
fun parseServerAddress(input: String): String? {
    val text = input.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null
    val url = parseUrl(if ("://" in text) text else "https://$text") ?: return null
    if (url.protocol != URLProtocol.HTTP && url.protocol != URLProtocol.HTTPS) return null
    if (url.host.isEmpty()) return null
    val port = if (url.port == url.protocol.defaultPort) "" else ":${url.port}"
    return "${url.protocol.name}://${url.host}$port${url.encodedPath.trimEnd('/')}"
}
