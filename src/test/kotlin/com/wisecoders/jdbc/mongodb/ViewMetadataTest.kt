package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`). Uses the `local` database like the
 * other integration tests, with the `fix_view_` prefixed collections and views dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class ViewMetadataTest : WithAssertions {

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        execute("local.getCollection('$VIEW').drop()")
        execute("local.getCollection('$SOURCE').drop()")
        execute("local.getCollection('$SOURCE').insertOne({name:'Java', qty:2})")
        execute("local.runCommand({create:'$VIEW', viewOn:'$SOURCE', pipeline:[{\$project: {bookName:'\$name', qty:1}}]})")
    }

    @AfterEach
    fun tearDown() {
        con.close()
    }

    @Test
    fun `getTables reports a view once, as a VIEW`() {
        val tableTypes: List<String> = tableTypesOf(VIEW)

        assertThat(tableTypes).containsExactly("VIEW")
    }

    @Test
    fun `getTables reports a collection as a TABLE`() {
        val tableTypes: List<String> = tableTypesOf(SOURCE)

        assertThat(tableTypes).containsExactly("TABLE")
    }

    @Test
    fun `getColumns reads the fields of a view from its documents`() {
        val columnNames: List<String> = columnNamesOf(VIEW)

        assertThat(columnNames).contains("bookName", "qty")
    }

    @Test
    fun `reading the columns of a view asks the server for no indexes`() {
        val failedBefore: Long = failedListIndexesCommands()

        columnNamesOf(VIEW)

        assertThat(failedListIndexesCommands())
            .`as`("listIndexes commands that the server refused")
            .isEqualTo(failedBefore)
    }

    @Test
    fun `getViewSource answers the createView call as text`() {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery("local.getViewSource('$VIEW')")
            assertThat(resultSet.next()).isTrue()

            assertThat(resultSet.getString(1))
                .startsWith("local.createView(\n\t\"$VIEW\",\n\t\"$SOURCE\",")
                .doesNotContain("Document{{")
        } finally {
            statement.close()
        }
    }

    private fun tableTypesOf(tableName: String): List<String> {
        val tableTypes: MutableList<String> = mutableListOf()
        val resultSet: ResultSet = con.metaData.getTables("local", null, null, null)
        while (resultSet.next()) {
            if (resultSet.getString("TABLE_NAME") == tableName) {
                tableTypes.add(resultSet.getString("TABLE_TYPE"))
            }
        }
        return tableTypes
    }

    private fun columnNamesOf(tableName: String): List<String> {
        val columnNames: MutableList<String> = mutableListOf()
        val resultSet: ResultSet = con.metaData.getColumns("local", null, tableName, null)
        while (resultSet.next()) {
            columnNames.add(resultSet.getString("COLUMN_NAME"))
        }
        return columnNames
    }

    private fun failedListIndexesCommands(): Long {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery("local.runCommand({serverStatus:1})")
            assertThat(resultSet.next()).`as`("a row from serverStatus").isTrue()
            val serverStatus: Document = resultSet.getObject(1) as Document
            val listIndexes: Document =
                serverStatus.getEmbedded(listOf("metrics", "commands", "listIndexes"), Document::class.java)
            return (listIndexes["failed"] as Number).toLong()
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

    companion object {
        private const val SOURCE = "fix_view_books"
        private const val VIEW = "fix_view_books_view"
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }
}
