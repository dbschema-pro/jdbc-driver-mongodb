package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`).
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class SharedClientConnectionTest : WithAssertions {

    companion object {
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }

    @Test
    fun `two connections to one URL share one MongoClient`() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        val first: Connection = DriverManager.getConnection(URL, null, null)
        val second: Connection = DriverManager.getConnection(URL, null, null)
        try {
            assertThat((second as MongoConnection).client.mongoClient)
                .isSameAs((first as MongoConnection).client.mongoClient)
        } finally {
            first.close()
            second.close()
        }
    }

    @Test
    fun `closing one of two connections to one URL leaves the other usable`() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        val first: Connection = DriverManager.getConnection(URL, null, null)
        val second: Connection = DriverManager.getConnection(URL, null, null)
        try {
            first.close()
            first.close()

            assertThat(databaseName(second)).isEqualTo("local")
        } finally {
            second.close()
        }
    }

    private fun databaseName(connection: Connection): String? {
        val statement: Statement = connection.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery("db.getName()")
            assertThat(resultSet.next()).`as`("a row from db.getName()").isTrue()
            return resultSet.getString(1)
        } finally {
            statement.close()
        }
    }
}
