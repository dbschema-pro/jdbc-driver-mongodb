package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`). The `fix_fk_names` database is dropped
 * per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class ForeignKeyNamesTest : WithAssertions {

    companion object {
        private const val DATABASE = "fix_fk_names"
        private const val URL =
            "mongodb://localhost:27017/$DATABASE?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        execute("client.getDatabase('$DATABASE').drop()")
        execute("db.customers.insertOne({_id: ObjectId('65aa00000000000000000001'), name: 'any name'})")
        execute(
            "db.orders.insertOne({customer_id: ObjectId('65aa00000000000000000001'), " +
                "customerRef: DBRef('customers', ObjectId('65aa00000000000000000001'))})"
        )
    }

    @AfterEach
    fun tearDown() {
        execute("client.getDatabase('$DATABASE').drop()")
        con.close()
    }

    @Test
    fun `two references from one collection to another report different names`() {
        // Reverse engineering reads every collection's columns before its keys, so a DBRef finds its target loaded
        readColumns("customers")
        readColumns("orders")

        val keys: List<Pair<String, String>> = importedKeys("orders")

        assertThat(keys.map { key: Pair<String, String> -> key.first })
            .containsExactlyInAnyOrder("customer_id", "customerRef")
        assertThat(keys.map { key: Pair<String, String> -> key.second }).doesNotHaveDuplicates()
    }

    private fun readColumns(collectionName: String) {
        val resultSet: ResultSet = con.metaData.getColumns(DATABASE, null, collectionName, null)
        while (resultSet.next()) {
            // reads every column, as DbSchema's reverse engineering does
        }
    }

    /** The column and the name of each key, as FKCOLUMN_NAME and FK_NAME report them. */
    private fun importedKeys(collectionName: String): List<Pair<String, String>> {
        val keys: MutableList<Pair<String, String>> = mutableListOf()
        val resultSet: ResultSet = con.metaData.getImportedKeys(DATABASE, null, collectionName)
        while (resultSet.next()) {
            keys.add(resultSet.getString("FKCOLUMN_NAME") to resultSet.getString("FK_NAME"))
        }
        return keys
    }

    private fun execute(query: String) {
        val statement: Statement = con.createStatement()
        try {
            statement.executeQuery(query)
        } finally {
            statement.close()
        }
    }
}
