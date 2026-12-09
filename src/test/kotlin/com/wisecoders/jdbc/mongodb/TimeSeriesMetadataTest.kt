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
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`). Uses the `local` database like the
 * other integration tests, with the `fix_ts_` prefixed collection dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class TimeSeriesMetadataTest : WithAssertions {

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        execute("local.getCollection('$TIME_SERIES').drop()")
        execute("local.runCommand({create: '$TIME_SERIES', timeseries: {timeField: 'ts'}})")
        execute("local.getCollection('$TIME_SERIES').insertOne({ts: new Date(), temperature: 21})")
    }

    @AfterEach
    fun tearDown() {
        execute("local.getCollection('$TIME_SERIES').drop()")
        con.close()
    }

    @Test
    fun `getTables lists a time-series collection`() {
        assertThat(tableNames()).contains(TIME_SERIES)
    }

    @Test
    fun `getTables leaves out the bucket collection that stores a time-series collection`() {
        assertThat(tableNames()).doesNotContain("system.buckets.$TIME_SERIES")
    }

    private fun tableNames(): List<String> {
        val tableNames: MutableList<String> = mutableListOf()
        val resultSet: ResultSet = con.metaData.getTables("local", null, null, null)
        while (resultSet.next()) {
            tableNames.add(resultSet.getString("TABLE_NAME"))
        }
        return tableNames
    }

    private fun execute(query: String) {
        val statement: Statement = con.createStatement()
        try {
            statement.executeQuery(query)
        } finally {
            statement.close()
        }
    }

    companion object {
        private const val TIME_SERIES = "fix_ts_weather"
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }
}
