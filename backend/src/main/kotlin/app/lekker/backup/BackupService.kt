package app.lekker.backup

import app.lekker.auth.Ctx
import app.lekker.auth.MeResponse
import app.lekker.auth.loadMe
import app.lekker.core.AppConfig
import app.lekker.core.EventBus
import app.lekker.core.MAX_NAME
import app.lekker.core.badRequest
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.core.realNow
import app.lekker.history.HouseholdEventDetails
import app.lekker.history.HouseholdEventKind
import app.lekker.history.recordHousehold
import app.lekker.household.HOUSEHOLD
import app.lekker.photos.PhotoService
import app.lekker.photos.isPhotoType
import app.lekker.photos.photoBase
import app.lekker.shopping.ItemChange
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import org.slf4j.LoggerFactory
import java.io.File
import java.sql.SQLException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

const val BACKUPS = "backups"

/** Automatic backups are made after this hour, UK time. */
private const val NIGHT = 3
private val zone = ZoneId.of("Europe/London")

/**
 * Backs up a household to a file, by itself or when asked, and makes a new household out of one. Every backup is
 * restored as a test before it counts, in a transaction that is then undone.
 */
class BackupService(config: AppConfig, private val events: EventBus, private val photos: PhotoService) {
    private val root = File(config.dataDir, "backups").apply { mkdirs() }
    private val log = LoggerFactory.getLogger(BackupService::class.java)

    /** Each holds a whole household in memory, so there's one at a time. */
    private val working = Mutex()

    suspend fun list(ctx: Ctx): BackupsDto = db { backups(ctx.householdId) }

    suspend fun configure(ctx: Ctx, settings: BackupSettings): BackupsDto {
        val dropped = db {
            val before = backups(ctx.householdId).settings
            saveBackupSettings(ctx.householdId, settings)
            val changes = listOfNotNull(
                ItemChange("backups", before.every, settings.every).takeIf { before.every != settings.every },
                ItemChange("backupsKept", before.keep.toString(), settings.keep.toString()).takeIf { before.keep != settings.keep },
            )
            if (changes.isNotEmpty()) {
                recordHousehold(ctx, HouseholdEventKind.SETTINGS_CHANGED, householdName(ctx.householdId), HouseholdEventDetails(changes = changes))
            }
            dropOldBackups(ctx.householdId)
        }
        deleteFiles(ctx.householdId, dropped)
        events.publish(ctx.householdId, BACKUPS)
        events.publish(ctx.householdId, HOUSEHOLD)
        return list(ctx)
    }

    suspend fun make(ctx: Ctx): BackupsDto {
        make(ctx.householdId, ctx.userId, realNow())
        return list(ctx)
    }

    /** A backup's file, and a name to download it as. */
    suspend fun download(ctx: Ctx, id: Long): Pair<File, String> {
        val (found, name) = db { findBackup(ctx.householdId, id) to householdName(ctx.householdId) }
        val (fileName, madeAt) = found
        val f = file(ctx.householdId, fileName)
        if (!f.exists()) notFound("That backup's file is missing")
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "household" }
        return f to "lekker-$slug-${madeAt.atZoneSameInstant(zone).toLocalDate()}.zip"
    }

    suspend fun restore(ctx: Ctx, id: Long): MeResponse = restore(ctx.userId, download(ctx, id).first)

    /** Makes a new household from a backup, owned by [userId], who's then in it. Nothing that's already here changes. */
    suspend fun restore(userId: Long, file: File): MeResponse = working.withLock {
        withContext(Dispatchers.IO) {
            try {
                restoreFrom(userId, BackupFile(file))
            } catch (e: UnreadableBackup) {
                badRequest(e.message!!)
            } catch (e: SQLException) {
                log.warn("Couldn't restore a backup", e)
                badRequest("That backup is damaged, so it can't be restored")
            }
        }
    }

    private suspend fun restoreFrom(userId: Long, file: BackupFile): MeResponse {
        val read = file.read(db { schemaVersion() })
        val (data, renamed) = withNewPhotoNames(read)
        val householdId = db { takeIds("households", 1).single() }
        try {
            file.eachPhoto(renamed.keys) { name, bytes ->
                val ending = name.substringAfter('.')
                if (photoEnding.matches(ending)) photos.putBack(householdId, "${renamed.getValue(photoBase(name))}.$ending", bytes)
            }
            return db {
                val name = newName(data, loadMe(userId).households.map { it.name })
                addHousehold(householdId, name, data, recognise(data.details.people, userId))
                moveIn(householdId, userId, realNow())
                loadMe(userId)
            }
        } catch (e: Exception) {
            photos.forget(householdId)
            throw e
        }
    }

    /** The household's own name, with the backup's date when they have one called that already. */
    private fun newName(data: HouseholdData, taken: List<String>): String {
        val name = data.details.household.text("name")?.trim().orEmpty().ifEmpty { "Restored household" }.take(MAX_NAME)
        if (name !in taken) return name
        val day = runCatching { OffsetDateTime.parse(data.details.madeAt).atZoneSameInstant(zone).format(dayFormat) }.getOrDefault("restored")
        val dated = "${name.take(MAX_NAME - 40)} (backup, $day)"
        return generateSequence(2) { it + 1 }.map { "$dated $it" }.let { sequenceOf(dated) + it }.first { it !in taken }
    }

    /** Photo files get names of our own: the ones in the backup could lead anywhere on the disk. Returns new names by old, without endings. */
    private fun withNewPhotoNames(data: HouseholdData): Pair<HouseholdData, Map<String, String>> {
        val renamed = mutableMapOf<String, String>()
        val rows = data.rows("photos").map { row ->
            val old = row.text("file_name").orEmpty()
            val ending = old.substringAfter('.', "")
            if (!photoEnding.matches(ending) || !isPhotoType(row.text("content_type"))) throw UnreadableBackup("That backup has something in it that isn't a photo")
            row.with("file_name", JsonPrimitive("${renamed.getOrPut(photoBase(old)) { UUID.randomUUID().toString() }}.$ending"))
        }
        return HouseholdData(data.details, data.tables + ("photos" to rows)) to renamed
    }

    /** Backs up every household that's due, over and over, until the server stops. */
    suspend fun keepOnSchedule() {
        while (true) {
            delay(5.minutes)
            try {
                makeDue(realNow())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error("Couldn't check for backups to make", e)
            }
        }
    }

    /** Makes the automatic backups that are due [at] a time. One missed while the server was off is made when it's back. */
    suspend fun makeDue(at: OffsetDateTime) {
        val today = at.atZoneSameInstant(zone).toLocalDate().atTime(NIGHT, 0).atZone(zone).toOffsetDateTime()
        val night = if (at < today) today.minusDays(1) else today
        for (householdId in db { householdsDue(night, at.minusHours(1)) }) {
            try {
                make(householdId, null, at)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error("The backup of household $householdId failed", e)
                db { recordBackupFailure(householdId, at) }
                events.publish(householdId, BACKUPS)
            }
        }
    }

    private suspend fun make(householdId: Long, userId: Long?, at: OffsetDateTime) {
        working.withLock {
            withContext(Dispatchers.IO) {
                val name = "${UUID.randomUUID()}.zip"
                val part = file(householdId, "$name.part").apply { parentFile.mkdirs() }
                // Left behind if the server stopped half way through one.
                part.parentFile.listFiles().orEmpty().filter { it.name.endsWith(".part") }.forEach { it.delete() }
                try {
                    val data = db { readHousehold(householdId, at) }
                    val files = photos.filesOf(householdId, data.rows("photos").mapNotNull { it.text("file_name") })
                    BackupFile(part).write(data, files)
                    check(BackupFile(part), data, files)
                    val made = file(householdId, name)
                    if (!part.renameTo(made)) error("Couldn't save $made")
                    val dropped = db {
                        recordBackup(householdId, name, made.length(), automatic = userId == null, userId, at, data)
                        dropOldBackups(householdId)
                    }
                    deleteFiles(householdId, dropped)
                } finally {
                    part.delete()
                }
            }
        }
        events.publish(householdId, BACKUPS)
    }

    /** Reads a new backup back and restores it, then undoes that. Throws unless every row and photo came back. */
    private suspend fun check(file: BackupFile, saved: HouseholdData, files: List<File>) {
        val read = file.read(saved.details.schema)
        db {
            val counts = addHousehold(takeIds("households", 1).single(), "Restore test", read, emptyMap())
            rollback()
            val short = saved.tables.filter { (table, rows) -> counts[table] != rows.size }.keys
            check(short.isEmpty()) { "The restore test lost rows from $short" }
        }
        val photosLeft = files.associateTo(mutableMapOf()) { it.name to it.length() }
        file.eachPhoto(files.map { photoBase(it.name) }.toSet()) { name, bytes -> photosLeft.remove(name, bytes.size.toLong()) }
        check(photosLeft.isEmpty()) { "The restore test lost ${photosLeft.size} photo files" }
    }

    private fun file(householdId: Long, name: String) = File(File(root, householdId.toString()), name)

    private suspend fun deleteFiles(householdId: Long, names: List<String>) =
        withContext(Dispatchers.IO) { names.forEach { file(householdId, it).delete() } }

    private companion object {
        val photoEnding = Regex("(thumb\\.)?[a-z0-9]{2,5}")
        val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
    }
}
