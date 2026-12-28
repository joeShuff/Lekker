package app.lekker.backup

import app.lekker.photos.MAX_PHOTO_BYTES
import app.lekker.photos.photoBase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** The biggest backup that can be uploaded. */
const val MAX_BACKUP_BYTES = 1024L * 1024 * 1024

/** The most data a backup can hold besides photos, unpacked. It's read into memory. */
private const val MAX_DATA_BYTES = 50 * 1024 * 1024

/** Goes up when an older Lekker couldn't make sense of the file any more. */
private const val FORMAT = 1

private const val DETAILS = "lekker-backup.json"

/** Something is wrong with a backup file. The message is for whoever chose it. */
class UnreadableBackup(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Someone the data mentions. Their email finds them again when it's restored. */
@Serializable
data class BackedUpPerson(val id: Long, val name: String, val email: String)

@Serializable
data class BackupDetails(
    val format: Int = FORMAT,
    /** The database version it came from. */
    val schema: Int,
    val lekkerVersion: String,
    val madeAt: String,
    val household: JsonObject,
    val people: List<BackedUpPerson>,
)

/** A household's data: its rows by table, as they are in the database. */
class HouseholdData(val details: BackupDetails, val tables: Map<String, List<JsonObject>>) {
    fun rows(table: String) = tables[table].orEmpty()
}

/** A backup: a zip with [DETAILS], `data/<table>.json` for each table and the files in `photos/`. */
class BackupFile(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun write(data: HouseholdData, photos: List<File>) = ZipOutputStream(file.outputStream().buffered()).use { zip ->
        fun entry(name: String, bytes: ByteArray) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
        entry(DETAILS, json.encodeToString(data.details).toByteArray())
        for ((table, rows) in data.tables) entry("data/$table.json", json.encodeToString(rows).toByteArray())
        zip.setLevel(Deflater.BEST_SPEED) // photos are compressed already
        for (photo in photos) entry("photos/${photo.name}", photo.readBytes())
    }

    /** Everything but the photos. [schema] is this server's database version: an older one's backup is fine, a newer one's isn't. */
    fun read(schema: Int): HouseholdData = reading { zip ->
        var left = MAX_DATA_BYTES
        fun text(name: String): String? {
            val entry = zip.getEntry(name) ?: return null
            val bytes = zip.getInputStream(entry).use { it.readNBytes(left + 1) }
            left -= bytes.size
            if (left < 0) throw UnreadableBackup("That backup is too big")
            return bytes.decodeToString()
        }
        val details = json.decodeFromString<BackupDetails>(text(DETAILS) ?: throw UnreadableBackup("That isn't a Lekker backup"))
        if (details.format > FORMAT || details.schema > schema) {
            throw UnreadableBackup("That backup is from a newer version of Lekker. Update this one first")
        }
        HouseholdData(details, BACKED_UP.associate { t -> t.name to (text("data/${t.name}.json")?.let { json.decodeFromString<List<JsonObject>>(it) } ?: emptyList()) })
    }

    /** Gives [use] each photo file whose name up to the first dot is in [bases]. */
    fun eachPhoto(bases: Set<String>, use: (name: String, bytes: ByteArray) -> Unit) = reading { zip ->
        for (entry in zip.entries()) {
            val name = entry.name.removePrefix("photos/")
            if (name == entry.name || photoBase(name) !in bases) continue
            val bytes = zip.getInputStream(entry).use { it.readNBytes(MAX_PHOTO_BYTES.toInt() + 1) }
            if (bytes.size > MAX_PHOTO_BYTES) throw UnreadableBackup("A photo in that backup is too big")
            use(name, bytes)
        }
    }

    private fun <T> reading(block: (ZipFile) -> T): T = try {
        ZipFile(file).use(block)
    } catch (e: java.io.IOException) {
        throw UnreadableBackup("That isn't a Lekker backup, or it's damaged", e)
    } catch (e: IllegalArgumentException) { // includes JSON that doesn't fit
        throw UnreadableBackup("That isn't a Lekker backup, or it's damaged", e)
    }
}
