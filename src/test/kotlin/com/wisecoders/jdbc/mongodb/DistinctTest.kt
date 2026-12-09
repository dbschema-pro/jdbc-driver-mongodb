package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import java.util.Date
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`). Uses the `local` database like the
 * other integration tests, with the `fix_distinct` collection dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class DistinctTest : WithAssertions {

    companion object {
        private const val COLLECTION = "fix_distinct"
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        execute("local.getCollection('$COLLECTION').drop()")
        execute(
            "local.$COLLECTION.insertMany([" +
                "{_id: 1, qty: 1, name: 'a', d: new Date(0)}," +
                "{_id: 2, qty: 2, name: 'b', d: new Date(0)}," +
                "{_id: 3, qty: 2, name: 'c'}])"
        )
    }

    @AfterEach
    fun tearDown() {
        con.close()
    }

    @Test
    fun `distinct on an int field answers Integer values`() {
        assertThat(rows("local.$COLLECTION.distinct('qty')")).containsExactlyInAnyOrder(1, 2)
    }

    @Test
    fun `distinct on a string field answers String values`() {
        assertThat(rows("local.$COLLECTION.distinct('name')")).containsExactlyInAnyOrder("a", "b", "c")
    }

    @Test
    fun `distinct on a date field answers Date values`() {
        assertThat(rows("local.$COLLECTION.distinct('d')")).containsExactly(Date(0))
    }

    @Test
    fun `distinct on a field that no document holds answers no rows`() {
        assertThat(rows("local.$COLLECTION.distinct('missing')")).isEmpty()
    }

    @Test
    fun `distinct with a filter answers the values of the matching documents only`() {
        assertThat(rows("local.$COLLECTION.distinct('qty', {_id: 1})")).containsExactly(1)
    }

    private fun rows(query: String): List<Any?> {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery(query)
            val rows: MutableList<Any?> = mutableListOf()
            while (resultSet.next()) {
                rows.add(resultSet.getObject(1))
            }
            return rows
        } finally {
            statement.close()
        }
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
