package app.lekker.sync

import app.lekker.core.now
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Answers are kept this long. A phone that has been offline for longer has bigger problems. */
const val CHANGES_KEPT_DAYS = 30L

/** A change without an answer after this long was cut off, say by a restart, so it may be tried again. */
private const val CUT_OFF_SECONDS = 60L

private fun mine(userId: Long, changeId: String) = (AppliedChanges.userId eq userId) and (AppliedChanges.changeId eq changeId)

/** Notes that a change is about to be applied, or finds out what became of it before. */
fun JdbcTransaction.receiveChange(userId: Long, changeId: String): Received {
    AppliedChanges.deleteWhere { (AppliedChanges.userId eq userId) and (startedAt less now().minusDays(CHANGES_KEPT_DAYS)) }
    val added = AppliedChanges.insertIgnore {
        it[AppliedChanges.userId] = userId
        it[AppliedChanges.changeId] = changeId
        it[startedAt] = now()
    }.insertedCount
    if (added > 0) return Received.New
    val row = AppliedChanges.selectAll().where { mine(userId, changeId) }.forUpdate().singleOrNull() ?: return Received.InProgress
    row[AppliedChanges.status]?.let { return Received.Applied(it, row[AppliedChanges.body]) }
    if (row[AppliedChanges.startedAt] > now().minusSeconds(CUT_OFF_SECONDS)) return Received.InProgress
    AppliedChanges.update({ mine(userId, changeId) }) { it[startedAt] = now() }
    return Received.New
}

fun JdbcTransaction.saveAnswer(userId: Long, changeId: String, status: Int, body: String?) {
    AppliedChanges.update({ mine(userId, changeId) }) {
        it[AppliedChanges.status] = status
        it[AppliedChanges.body] = body
    }
}

fun JdbcTransaction.forgetChange(userId: Long, changeId: String) {
    AppliedChanges.deleteWhere { mine(userId, changeId) }
}
