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
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`). The `fix_shell_` prefixed databases
 * are dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class ShellDatabaseMethodsTest : WithAssertions {

    companion object {
        private const val DATABASE = "fix_shell_methods"
        private const val OTHER_DATABASE = "fix_shell_methods_other"
        private const val NEW_DATABASE = "fix_shell_methods_new"
        private const val URL =
            "mongodb://localhost:27017/$DATABASE?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        for (database in listOf(DATABASE, OTHER_DATABASE, NEW_DATABASE)) {
            execute("client.getDatabase('$database').drop()")
        }
        execute("client.getDatabase('$DATABASE').getCollection('b_coll').insertOne({_id: 1})")
        execute("client.getDatabase('$DATABASE').getCollection('a_coll').insertOne({_id: 1})")
    }

    @AfterEach
    fun tearDown() {
        for (database in listOf(DATABASE, OTHER_DATABASE, NEW_DATABASE)) {
            execute("client.getDatabase('$database').drop()")
        }
        con.close()
    }

    @Test
    fun `getCollectionNames answers the collection names in sorted order`() {
        assertThat(rows("db.getCollectionNames()")).containsExactly("a_coll", "b_coll")
    }

    @Test
    fun `getSiblingDB answers the named database`() {
        assertThat(rows("db.getSiblingDB('$OTHER_DATABASE').getName()")).containsExactly(OTHER_DATABASE)
    }

    @Test
    fun `aggregate on a database runs a database-level pipeline`() {
        val currentOperations: List<Any?> =
            rows("db.getSiblingDB('admin').aggregate([{\$currentOp: {allUsers: true}}])")

        assertThat(currentOperations).isNotEmpty()
    }

    @Test
    fun `adminCommand runs the command on the admin database`() {
        val result: Document = rows("db.adminCommand({listDatabases: 1})").single() as Document

        assertThat(result.getList("databases", Document::class.java).map { database: Document -> database["name"] })
            .contains(DATABASE)
    }

    @Test
    fun `stats answers the statistics of the database`() {
        val stats: Document = rows("db.stats()").single() as Document

        assertThat(stats["db"]).isEqualTo(DATABASE)
    }

    @Test
    fun `version answers the server version`() {
        val buildInfo: Document = rows("db.runCommand({buildInfo: 1})").single() as Document

        assertThat(rows("db.version()")).containsExactly(buildInfo["version"])
    }

    @Test
    fun `getCollectionInfos answers one document per collection`() {
        val names: List<Any?> = rows("db.getCollectionInfos()").map { info: Any? -> (info as Document)["name"] }

        assertThat(names).containsExactlyInAnyOrder("a_coll", "b_coll")
    }

    @Test
    fun `stats on a collection answers its storage and index sizes`() {
        val stats: Document = rows("db.a_coll.stats()").single() as Document

        assertThat(stats).containsKeys("storageSize", "totalIndexSize")
    }

    @Nested
    inner class Use {

        @ParameterizedTest
        @ValueSource(strings = [OTHER_DATABASE, NEW_DATABASE])
        fun `use switches the database of the next statements`(database: String) {
            execute("client.getDatabase('$OTHER_DATABASE').getCollection('any_coll').insertOne({_id: 1})")

            execute("use('$database')")

            assertThat(rows("db.getName()")).containsExactly(database)
        }
    }

    @Nested
    inner class ArrayResults {

        @Test
        fun `a statement that answers a JavaScript array answers one row per element`() {
            val rows: List<Any?> = rows("db.getCollectionNames().map(function(n){ return {name: n}; })")

            assertThat(rows).containsExactly(Document("name", "a_coll"), Document("name", "b_coll"))
        }

        @Test
        fun `the Space Usage drill-down statement answers one row per collection`() {
            val rows: List<Any?> = rows(
                "db.getSiblingDB('$DATABASE').getCollectionNames().map(function(name) {" +
                    " var s = db.getSiblingDB('$DATABASE').getCollection(name).stats();" +
                    " return {name: name, storageSize: s.storageSize || 0, totalIndexSize: s.totalIndexSize || 0};" +
                    " }).sort(function(a, b) { return (b.storageSize + b.totalIndexSize) - (a.storageSize + a.totalIndexSize); }).slice(0, 200)"
            )

            assertThat(rows.map { row: Any? -> (row as Document)["name"] })
                .containsExactlyInAnyOrder("a_coll", "b_coll")
            assertThat(rows).allSatisfy { row: Any? ->
                assertThat(row as Document).containsKeys("storageSize", "totalIndexSize")
            }
        }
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
