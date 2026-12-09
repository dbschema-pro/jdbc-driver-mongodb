package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:7`). Uses the `local`
 * database like the other integration tests, with `fix_` prefixed collections dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class CreateViewTest : WithAssertions {

    companion object {
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        for (collection in listOf("fix_view", "fix_view_src")) {
            execute("local.getCollection('$collection').drop()")
        }
    }

    @AfterEach
    fun tearDown() {
        con.close()
    }

    @Test
    fun `createView stores its pipeline`() {
        execute("local.fix_view_src.insertMany([{_id: 1, qty: 1}, {_id: 2, qty: 2}, {_id: 3, qty: 2}])")

        execute("local.createView('fix_view', 'fix_view_src', [{\$match: {qty: 2}}, {\$project: {qty: 1}}])")

        assertThat(storedPipeline("fix_view")).containsExactly(
            Document("\$match", Document("qty", 2)),
            Document("\$project", Document("qty", 1)),
        )
        assertThat(countRows("local.fix_view.find()")).isEqualTo(2)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "local.createView('fix_view', 'fix_view_src')",
            "local.createView('fix_view', 'fix_view_src', [], {collation: {locale: 'en'}})",
        ],
    )
    fun `createView with arguments other than a name, a source and a pipeline fails instead of doing nothing`(
        statement: String,
    ) {
        assertThatThrownBy { execute(statement) }
            .isInstanceOf(SQLException::class.java)
            .hasMessageContaining("createView takes a view name, a source collection name and a pipeline array")
    }

    private fun storedPipeline(
        viewName: String,
    ): List<*> {
        val reply: Document = firstObject("local.runCommand({listCollections: 1, filter: {name: '$viewName'}})") as Document
        val collections: List<*> = reply.getEmbedded(listOf("cursor", "firstBatch"), List::class.java)
        assertThat(collections).`as`("the listed collections named $viewName").hasSize(1)
        return (collections[0] as Document).getEmbedded(listOf("options", "pipeline"), List::class.java)
    }

    private fun execute(query: String) {
        val statement: Statement = con.createStatement()
        try {
            statement.executeQuery(query)
        } finally {
            statement.close()
        }
    }

    private fun firstObject(query: String): Any? {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery(query)
            assertThat(resultSet.next()).`as`("a row from: $query").isTrue()
            return resultSet.getObject(1)
        } finally {
            statement.close()
        }
    }

    private fun countRows(query: String): Int {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery(query)
            var rows: Int = 0
            while (resultSet.next()) {
                rows++
            }
            return rows
        } finally {
            statement.close()
        }
    }
}
