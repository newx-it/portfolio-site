package portfolio

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types

// database class
class Database(config: Config) {
    private val ds = HikariDataSource(HikariConfig().apply {
        jdbcUrl = config.dbUrl
        username = config.dbUser
        password = config.dbPassword
        maximumPoolSize = 8
    })

    // Runs the schema from resources/db/schema.sql.
    fun migrate() {
        val sql = Database::class.java.getResourceAsStream("/db/schema.sql")!!
            .bufferedReader().use { it.readText() }
        txBlocking { c -> c.createStatement().use { it.execute(sql) } }
    }

	// gets a db connection,
	// forces NO autosave,
	// runs custom code,
	// then commits after.
	// if it errors, rolls back
    fun <T> txBlocking(block: (Connection) -> T): T = ds.connection.use { c ->
        c.autoCommit = false
        try {
            val result = block(c)
            c.commit()
            result
        } catch (e: Throwable) {
            c.rollback()
            throw e
        }
    }

    // Single connection, autocommit. JDBC is blocking, so it runs on the IO dispatcher.
    suspend fun <T> query(block: (Connection) -> T): T =
        withContext(Dispatchers.IO) { ds.connection.use(block) }

    // One transaction: commits if block returns, rolls back if it throws.
    suspend fun <T> tx(block: (Connection) -> T): T =
        withContext(Dispatchers.IO) { txBlocking(block) }
}

// jdbc helpers

// selects a connection
fun <T> Connection.select(sql: String, vararg params: Any?, map: (ResultSet) -> T): List<T> =
    prepareStatement(sql).use { ps ->
        ps.bindAll(params)
        ps.executeQuery().use { rs ->
            buildList<T> { while (rs.next()) add(map(rs)) }
        }
    }

// updates a connection
fun Connection.update(sql: String, vararg params: Any?): Int =
    prepareStatement(sql).use { ps ->
        ps.bindAll(params)
        ps.executeUpdate()
    }

// sends a whole "project" into the db.
private fun PreparedStatement.bindAll(params: Array<out Any?>) {
    params.forEachIndexed { i, p ->
        when (p) {
            null -> setNull(i + 1, Types.OTHER)   // luts postgres infer unknown types
            is ByteArray -> setBytes(i + 1, p)
            else -> setObject(i + 1, p)
        }
    }
}
