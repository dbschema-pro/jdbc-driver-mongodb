package com.wisecoders.jdbc.mongodb

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import java.util.Properties
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources

/**
 * Reads what the driver logs through the test classpath's logback configuration, whose console appender writes each
 * line to the current [System.out].
 */
@ResourceLock(Resources.SYSTEM_OUT)
@ResourceLock(Resources.SYSTEM_PROPERTIES)
class DriverLogTest : WithAssertions {

    @Test
    fun `connecting logs neither the password of the URL nor its trust store password`() {
        val previousTrustStorePassword: String? = System.getProperty("javax.net.ssl.trustStorePassword")
        try {
            val output: String = capturedOutput {
                try {
                    JdbcDriver().connect(
                        "mongodb://anyuser:urlsecret@localhost:1/anydb?serverSelectionTimeoutMS=1&trustStorePassword=storesecret",
                        Properties(),
                    ).close()
                } catch (_: SQLException) {
                    // no server listens on port 1
                }
            }

            assertThat(output).contains("localhost:1").doesNotContain("urlsecret").doesNotContain("storesecret")
        } finally {
            if (previousTrustStorePassword == null) {
                System.clearProperty("javax.net.ssl.trustStorePassword")
            } else {
                System.setProperty("javax.net.ssl.trustStorePassword", previousTrustStorePassword)
            }
        }
    }

    @Test
    @Disabled("needs a local MongoDB, e.g. `docker run -d -p 27017:27017 mongo:8`")
    fun `reading the columns of a collection logs no INFO line per field`() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        val con: Connection = DriverManager.getConnection(
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000",
            null,
            null,
        )
        try {
            execute(con, "local.getCollection('fix_log_fields').drop()")
            execute(con, "local.fix_log_fields.insertOne({alpha_field: 1, beta_field: 2, gamma_field: 3})")

            val output: String = capturedOutput {
                val resultSet: ResultSet = con.metaData.getColumns("local", null, "fix_log_fields", null)
                while (resultSet.next()) {
                    // reads every column, as DbSchema's reverse engineering does
                }
            }

            assertThat(output.lines().filter { line: String -> "[INFO " in line })
                .noneMatch { line: String -> "alpha_field" in line }
        } finally {
            con.close()
        }
    }

    private fun capturedOutput(action: () -> Unit): String {
        val previousOut: PrintStream = System.out
        val captured = ByteArrayOutputStream()
        System.setOut(PrintStream(captured, true, StandardCharsets.UTF_8))
        try {
            action()
        } finally {
            System.setOut(previousOut)
        }
        return captured.toString(StandardCharsets.UTF_8)
    }

    private fun execute(
        con: Connection,
        query: String,
    ) {
        val statement: Statement = con.createStatement()
        try {
            statement.executeQuery(query)
        } finally {
            statement.close()
        }
    }
}
