package app.lekker.core

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.sql.SQLException
import javax.sql.DataSource

object Db {
    lateinit var database: Database
        private set
    lateinit var dataSource: HikariDataSource
        private set

    fun init(config: AppConfig) {
        if (::dataSource.isInitialized && !dataSource.isClosed) return
        dataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = config.databaseUrl
            username = config.databaseUser
            password = config.databasePassword
            maximumPoolSize = 10
        })
        migrate(dataSource)
        database = Database.connect(dataSource)
    }

    fun migrate(ds: DataSource) {
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate()
    }
}

private val log = LoggerFactory.getLogger("lekker.db")

/** Run a block in a database transaction off the request thread. */
suspend fun <T> db(block: JdbcTransaction.() -> T): T = withContext(Dispatchers.IO) {
    try {
        transaction(Db.database) { block() }
    } catch (e: SQLException) {
        if (!e.refusedValue()) throw e
        // Limits.kt should catch these first, so this is worth knowing about. Only the cause, as Exposed's own error quotes the values.
        log.warn("The database refused a value", e.cause ?: e)
        badRequest("Lekker can't save that. Check it for odd characters, or anything far too long or too big")
    }
}

/** Whether the database refused what it was given (a "data exception" or "program limit exceeded"), rather than failing. */
private fun SQLException.refusedValue(): Boolean = sqlState?.take(2) in setOf("22", "54")
