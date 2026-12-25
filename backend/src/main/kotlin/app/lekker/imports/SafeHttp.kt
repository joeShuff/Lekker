package app.lekker.imports

import app.lekker.core.badRequest
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Fetches pages and photos for imports, refusing the home network. Shared by import plugins. */
object SafeHttp {
    private val client = HttpClient.newBuilder()
        // Redirects are followed by hand so each hop is checked: a public page could redirect to the router.
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(10))
        .build()
    private const val UA = "Mozilla/5.0 (compatible; Lekker recipe import)"

    /** Only fetch public http(s) addresses, so recipe import can't be used to poke at the home network. */
    fun checkUrl(url: String): URI {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: badRequest("That isn't a link")
        if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) badRequest("Use an http or https link")
        val addresses = runCatching { InetAddress.getAllByName(uri.host).toList() }.getOrNull() ?: badRequest("Couldn't find ${uri.host}")
        if (!addresses.all(::isPublic)) badRequest("Lekker only imports from public websites")
        return uri
    }

    /**
     * Not the home network: no loopback, private, link-local, IPv6 unique-local (fc00::/7) or
     * carrier-grade NAT (100.64.0.0/10, which Tailscale uses) addresses, nor IPv6 ones that a
     * gateway turns into an IPv4 address (NAT64 64:ff9b::/16 and 6to4 2002::/16).
     * shortcut: the address is looked up again when connecting, so a DNS server that answers
     * differently the second time could still get through. Fine for a household app.
     */
    fun isPublic(a: InetAddress): Boolean {
        val b = a.address
        val uniqueLocal = b.size == 16 && (b[0].toInt() and 0xfe) == 0xfc
        val cgnat = b.size == 4 && (b[0].toInt() and 0xff) == 100 && (b[1].toInt() and 0xc0) == 64
        val translated = b.size == 16 && (b[0].toInt() == 0x00 && b[1].toInt() == 0x64 && b[2] == 0xff.toByte() && b[3] == 0x9b.toByte() ||
            b[0].toInt() == 0x20 && b[1].toInt() == 0x02)
        return !(a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress ||
            a.isMulticastAddress || uniqueLocal || cgnat || translated)
    }

    fun fetch(start: URI, maxBytes: Int = 5 * 1024 * 1024): Pair<ByteArray, String?> {
        var uri = start
        var res = send(uri)
        repeat(5) {
            val location = res.headers().firstValue("location").orElse(null)
            if (res.statusCode() !in 300..399 || location == null) return@repeat
            res.body().close()
            uri = checkUrl(uri.resolve(location).toString())
            res = send(uri)
        }
        if (res.statusCode() !in 200..299) badRequest("That page answered ${res.statusCode()}")
        val bytes = res.body().readAnswer(maxBytes, cut = true)
        return bytes to res.headers().firstValue("content-type").orElse(null)
    }

    private fun send(uri: URI): HttpResponse<java.io.InputStream> {
        val req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,image/*;q=0.9,*/*;q=0.8").GET().build()
        return runCatching { client.send(req, HttpResponse.BodyHandlers.ofInputStream()) }
            .getOrElse { badRequest("Couldn't load that page: ${it.message}") }
    }
}
