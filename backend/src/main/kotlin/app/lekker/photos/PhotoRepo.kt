package app.lekker.photos

import app.lekker.core.now
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll

/** Where a photo's file is and what it is. */
data class StoredPhoto(val fileName: String, val contentType: String)

fun JdbcTransaction.insertPhoto(householdId: Long, uploadedBy: Long, fileName: String, contentType: String, width: Int?, height: Int?): Long =
    Photos.insertAndGetId {
        it[Photos.householdId] = householdId
        it[Photos.fileName] = fileName
        it[Photos.contentType] = contentType
        it[Photos.width] = width
        it[Photos.height] = height
        it[Photos.uploadedBy] = uploadedBy
        it[createdAt] = now()
    }.value

fun JdbcTransaction.findPhoto(householdId: Long, id: Long): StoredPhoto? =
    Photos.selectAll().where { (Photos.id eq id) and (Photos.householdId eq householdId) }.singleOrNull()
        ?.let { StoredPhoto(it[Photos.fileName], it[Photos.contentType]) }
