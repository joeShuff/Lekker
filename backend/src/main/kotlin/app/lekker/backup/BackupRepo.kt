package app.lekker.backup

import app.lekker.core.LEKKER_VERSION
import app.lekker.core.badRequest
import app.lekker.core.iso
import app.lekker.core.notFound
import app.lekker.household.HouseholdMembers
import app.lekker.household.Households
import app.lekker.household.OVEN_SCALES
import app.lekker.household.UNIT_SYSTEMS
import app.lekker.household.Users
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.sql.Connection
import java.sql.ResultSet
import java.time.OffsetDateTime

// The list and settings

fun JdbcTransaction.backups(householdId: Long): BackupsDto {
    val h = Households.selectAll().where { Households.id eq householdId }.single()
    val list = HouseholdBackups.join(Users, JoinType.LEFT, HouseholdBackups.madeBy, Users.id).selectAll()
        .where { HouseholdBackups.householdId eq householdId }
        .orderBy(HouseholdBackups.madeAt to SortOrder.DESC, HouseholdBackups.id to SortOrder.DESC)
        .map {
            BackupDto(
                it[HouseholdBackups.id].value, it[HouseholdBackups.madeAt].iso(), it[HouseholdBackups.automatic], it.getOrNull(Users.displayName),
                it[HouseholdBackups.sizeBytes], it[HouseholdBackups.recipes], it[HouseholdBackups.meals], it[HouseholdBackups.photos],
            )
        }
    return BackupsDto(BackupSettings(h[Households.backupEvery], h[Households.backupKeep]), h[Households.backupFailedAt]?.iso(), list)
}

fun JdbcTransaction.saveBackupSettings(householdId: Long, settings: BackupSettings) {
    if (settings.every !in BACKUP_EVERY) badRequest("Backups can be off, daily or weekly")
    if (settings.keep !in 1..MAX_BACKUPS_KEPT) badRequest("Keep between 1 and $MAX_BACKUPS_KEPT backups")
    Households.update({ Households.id eq householdId }) {
        it[backupEvery] = settings.every
        it[backupKeep] = settings.keep
        if (settings.every == "off") it[backupFailedAt] = null
    }
}

/** The file name of a backup and when it was made, or a 404. */
fun JdbcTransaction.findBackup(householdId: Long, id: Long): Pair<String, OffsetDateTime> = HouseholdBackups.selectAll()
    .where { (HouseholdBackups.id eq id) and (HouseholdBackups.householdId eq householdId) }.singleOrNull()
    ?.let { it[HouseholdBackups.fileName] to it[HouseholdBackups.madeAt] } ?: notFound("Backup not found")

fun JdbcTransaction.householdName(householdId: Long): String =
    Households.select(Households.name).where { Households.id eq householdId }.single()[Households.name]

fun JdbcTransaction.recordBackup(householdId: Long, fileName: String, size: Long, automatic: Boolean, userId: Long?, at: OffsetDateTime, data: HouseholdData) {
    HouseholdBackups.insert {
        it[HouseholdBackups.householdId] = householdId
        it[HouseholdBackups.fileName] = fileName
        it[sizeBytes] = size
        it[HouseholdBackups.automatic] = automatic
        it[madeBy] = userId
        it[madeAt] = at
        it[recipes] = data.rows("recipes").size
        it[meals] = data.rows("meal_plan").size
        it[photos] = data.rows("photos").size
    }
    if (automatic) Households.update({ Households.id eq householdId }) { it[backupFailedAt] = null }
}

fun JdbcTransaction.recordBackupFailure(householdId: Long, at: OffsetDateTime) {
    Households.update({ Households.id eq householdId }) { it[backupFailedAt] = at }
}

/** Forgets the backups there are too many of, oldest first, and returns their file names. */
fun JdbcTransaction.dropOldBackups(householdId: Long): List<String> {
    val keep = Households.select(Households.backupKeep).where { Households.id eq householdId }.single()[Households.backupKeep]
    val old = HouseholdBackups.selectAll().where { HouseholdBackups.householdId eq householdId }
        .orderBy(HouseholdBackups.madeAt to SortOrder.DESC, HouseholdBackups.id to SortOrder.DESC)
        .groupBy { it[HouseholdBackups.automatic] }
        .flatMap { (automatic, list) -> list.drop(if (automatic) keep else ASKED_FOR_KEPT) }
    HouseholdBackups.deleteWhere { HouseholdBackups.id inList old.map { it[id] } }
    return old.map { it[HouseholdBackups.fileName] }
}

/**
 * The households whose automatic backup hasn't been made since [night], the last time they were due. One that failed
 * waits until after [retryBefore]. A household nobody is in, or that's newer than [night], isn't backed up.
 */
fun JdbcTransaction.householdsDue(night: OffsetDateTime, retryBefore: OffsetDateTime): List<Long> {
    val latest = HouseholdBackups.madeAt.max()
    val last = HouseholdBackups.select(HouseholdBackups.householdId, latest).where { HouseholdBackups.automatic eq true }
        .groupBy(HouseholdBackups.householdId).associate { it[HouseholdBackups.householdId] to it[latest] }
    return Households.selectAll()
        .where { (Households.backupEvery neq "off") and (Households.createdAt less night) and (Households.id inSubQuery HouseholdMembers.select(HouseholdMembers.householdId)) }
        .orderBy(Households.id to SortOrder.ASC)
        .filter { h ->
            val since = if (h[Households.backupEvery] == "weekly") night.minusDays(6) else night
            val made = last[h[Households.id].value]
            (made == null || made < since) && h.failedBefore(retryBefore)
        }
        .map { it[Households.id].value }
}

private fun ResultRow.failedBefore(time: OffsetDateTime) = this[Households.backupFailedAt]?.let { it < time } ?: true

// The data

private val json = Json

/** The database version: the number of the last migration. */
fun JdbcTransaction.schemaVersion(): Int = jdbc.prepareStatement("SELECT max(version::int) FROM flyway_schema_history WHERE success")
    .use { it.executeQuery().list { getInt(1) }.single() }

/** All of a household's data, as it was at one moment. Has to be the first thing in its transaction. */
fun JdbcTransaction.readHousehold(householdId: Long, at: OffsetDateTime): HouseholdData {
    // Otherwise a change between two of these reads could leave a row pointing at one that isn't there.
    jdbc.createStatement().use { it.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ") }
    val household = rows("households", "id = ?", householdId).single()
    val tables = BACKED_UP.associate { it.name to rows(it.name, it.where, householdId) }
    val mentioned = BACKED_UP.flatMap { t ->
        val columns = t.refs.filterValues { it.table == USERS }.keys
        tables.getValue(t.name).flatMap { row -> columns.mapNotNull(row::long) }
    }.distinct()
    val people = Users.selectAll().where { Users.id inList mentioned }
        .map { BackedUpPerson(it[Users.id].value, it[Users.displayName], it[Users.email]) }
    return HouseholdData(BackupDetails(schema = schemaVersion(), lekkerVersion = LEKKER_VERSION, madeAt = at.iso(), household = household, people = people), tables)
}

/** Table and column names come from [BACKED_UP], never from a request. */
private fun JdbcTransaction.rows(table: String, where: String, householdId: Long): List<JsonObject> =
    jdbc.prepareStatement("SELECT row_to_json(t)::text FROM $table t WHERE $where").use { s ->
        s.setLong(1, householdId)
        s.executeQuery().list { json.decodeFromString<JsonObject>(getString(1)) }
    }

/** Takes ids for new rows. They're never given out again, even if this is rolled back. */
fun JdbcTransaction.takeIds(table: String, count: Int): List<Long> =
    jdbc.prepareStatement("SELECT nextval(pg_get_serial_sequence(?, 'id')) FROM generate_series(1, ?)").use { s ->
        s.setString(1, table)
        s.setInt(2, count)
        s.executeQuery().list { getLong(1) }
    }

/**
 * Adds a household with everything in [data], with new ids throughout, so it can never touch what's already there.
 * [data] may come from a stranger's file. Returns how many rows went into each table.
 *
 * @param people who the ids of people in the backup are here. Anyone else becomes nobody.
 */
fun JdbcTransaction.addHousehold(householdId: Long, name: String, data: HouseholdData, people: Map<Long, Long>): Map<String, Int> {
    val ids = object : NewIds {
        val known = mutableMapOf<String, MutableMap<Long, Long>>(USERS to people.toMutableMap())
        val unused = mutableMapOf<Pair<String, Long>, Long>()
        override fun find(table: String, old: Long) = known[table]?.get(old)
        override fun findOrUnused(table: String, old: Long) =
            find(table, old) ?: unused.getOrPut(table to old) { takeIds(table, 1).single() }
    }
    for (t in BACKED_UP) {
        val old = data.rows(t.name).mapNotNull { it.long("id") }.sorted()
        if (old.isNotEmpty()) ids.known[t.name] = old.zip(takeIds(t.name, old.size)).toMap(mutableMapOf())
    }

    val h = data.details.household
    val household = (h - listOf("backup_failed_at") + mapOf("id" to JsonPrimitive(householdId), "name" to JsonPrimitive(name)))
        .filterNot { (column, _) -> (column == "unit_system" && h.text(column) !in UNIT_SYSTEMS) || (column == "oven_scale" && h.text(column) !in OVEN_SCALES) }
    insertRows("households", listOf(JsonObject(household)))
    return BACKED_UP.associate { t ->
        // By id, so a row that points at another of its own table comes after it.
        val rows = data.rows(t.name).sortedBy { it.long("id") }.mapNotNull { t.renumber(it, householdId, ids) }
        rows.chunked(1000).forEach { insertRows(t.name, it) }
        t.name to rows.size
    }
}

/** Columns the backup doesn't have, because it's older, get their default. Ones this database doesn't have are left out. */
private fun JdbcTransaction.insertRows(table: String, rows: List<JsonObject>) {
    val sent = rows.flatMapTo(mutableSetOf()) { it.keys }
    val columns = jdbc.prepareStatement("SELECT quote_ident(column_name), column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = ?").use { s ->
        s.setString(1, table)
        s.executeQuery().list { getString(1) to getString(2) }
    }.filter { it.second in sent }.joinToString { it.first }
    jdbc.prepareStatement("INSERT INTO $table ($columns) SELECT $columns FROM json_populate_recordset(NULL::$table, ?::json)").use { s ->
        s.setString(1, json.encodeToString(rows))
        s.executeUpdate()
    }
}

/**
 * The people in a backup who are here too: [userId], and anyone they share a household with now. Others stay nobody,
 * so a file can't say who else has an account, or put words in a stranger's mouth.
 */
fun JdbcTransaction.recognise(people: List<BackedUpPerson>, userId: Long): Map<Long, Long> {
    val mine = HouseholdMembers.select(HouseholdMembers.householdId).where { HouseholdMembers.userId eq userId }
    val known = HouseholdMembers.join(Users, JoinType.INNER, HouseholdMembers.userId, Users.id).select(Users.id, Users.email)
        .where { HouseholdMembers.householdId inSubQuery mine }.toList()
        .plus(Users.select(Users.id, Users.email).where { Users.id eq userId })
        .associate { it[Users.email].lowercase() to it[Users.id].value }
    return people.mapNotNull { p -> known[p.email.lowercase()]?.let { p.id to it } }.toMap()
}

/** Makes [userId] the owner of a restored household, and puts them in it. */
fun JdbcTransaction.moveIn(householdId: Long, userId: Long, at: OffsetDateTime) {
    HouseholdMembers.insert {
        it[HouseholdMembers.householdId] = householdId
        it[HouseholdMembers.userId] = userId
        it[role] = "owner"
        it[joinedAt] = at
    }
    Users.update({ Users.id eq userId }) { it[currentHouseholdId] = householdId }
}

private val JdbcTransaction.jdbc get() = connection.connection as Connection

private fun <T> ResultSet.list(row: ResultSet.() -> T): List<T> = use { buildList { while (next()) add(row()) } }
