package app.lekker.imports

import app.lekker.core.badRequest
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.cio.MultipartEvent
import io.ktor.http.cio.parseMultipart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveChannel
import io.ktor.utils.io.jvm.javaio.copyTo
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import java.io.File

/** The longest text one field of an import can have, in bytes. The longest there is are links, passwords and keys. */
private const val MAX_FIELD_BYTES = 10_000

/** An import from Bring! asks two things about each list, so this is far more than any form has. */
private const val MAX_FIELDS = 500

/**
 * Reads an import's form: the text of each field, by its id. Files go to temporary ones, which are added to [files] as
 * they're made so the caller can delete them whatever happens, or are skipped without it.
 *
 * Ktor's own `receiveMultipart` has one limit for text and files alike, and holds text in memory, so a limit that lets
 * an export through would let text of that size in too.
 */
suspend fun ApplicationCall.receiveImportForm(files: MutableMap<String, File>? = null): Map<String, String> = coroutineScope {
    val type = request.contentType()
    if (!type.match(ContentType.MultiPart.FormData) || type.parameter("boundary") == null) badRequest("Send the import as a form")
    val values = mutableMapOf<String, String>()
    var parts = 0
    parseMultipart(receiveChannel(), type.toString(), request.headers[HttpHeaders.ContentLength]?.toLongOrNull(), MAX_IMPORT_BYTES).consumeEach { event ->
        if (event is MultipartEvent.MultipartPart) {
            if (++parts > MAX_FIELDS) badRequest("That's more than an import needs")
            val about = event.headers.await()[HttpHeaders.ContentDisposition]?.let { ContentDisposition.parse(it.toString()) }
            val name = about?.parameter(ContentDisposition.Parameters.Name)
            val isFile = about?.parameter(ContentDisposition.Parameters.FileName) != null
            if (name != null && !isFile) {
                val bytes = event.body.readRemaining(MAX_FIELD_BYTES + 1L).readByteArray()
                if (bytes.size > MAX_FIELD_BYTES) badRequest("That's more text than an import needs")
                values[name] = bytes.decodeToString()
            } else if (name != null && files != null && name !in files) {
                withContext(Dispatchers.IO) {
                    val tmp = File.createTempFile("lekker-import", ".upload")
                    files[name] = tmp
                    tmp.outputStream().use { event.body.copyTo(it) }
                }
            }
        }
        event.releaseSuspend()
    }
    values
}
