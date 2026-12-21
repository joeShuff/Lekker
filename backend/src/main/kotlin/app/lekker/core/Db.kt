package app.lekker.core

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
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
        // Pull requests are written side by side, so V6 can go live before V5. Without outOfOrder
        // the server would then refuse to start once V5 arrived.
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").outOfOrder(true).load().migrate()
    }
}

/** Run a block in a database transaction off the request thread. */
suspend fun <T> db(block: JdbcTransaction.() -> T): T =
    withContext(Dispatchers.IO) { transaction(Db.database) { block() } }
