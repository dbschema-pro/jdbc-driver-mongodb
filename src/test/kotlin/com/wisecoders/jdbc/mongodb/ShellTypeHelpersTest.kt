package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import java.util.stream.Stream
import org.assertj.core.api.WithAssertions
import org.bson.BsonTimestamp
import org.bson.Document
import org.bson.types.Binary
import org.bson.types.MaxKey
import org.bson.types.MinKey
import org.bson.types.ObjectId
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:8`). Uses the `local` database like the
 * other integration tests, with the `fix_type_helpers` collection dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class ShellTypeHelpersTest : WithAssertions {

    companion object {
        private const val COLLECTION = "fix_type_helpers"
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"

        @JvmStatic
        fun storedValues(): Stream<Arguments> = Stream.of(
            Arguments.of("NumberLong(5)", 5L),
            Arguments.of("NumberLong(-7)", -7L),
            Arguments.of("NumberLong(\"9007199254740993\")", 9007199254740993L),
            Arguments.of("NumberInt(5)", 5),
            Arguments.of("NumberInt(\"7\")", 7),
            Arguments.of("Timestamp(1, 2)", BsonTimestamp(1, 2)),
            Arguments.of("Timestamp({t: 3, i: 4})", BsonTimestamp(3, 4)),
            Arguments.of("BinData(0, \"AQID\")", Binary(0, byteArrayOf(1, 2, 3))),
            Arguments.of("MinKey()", MinKey()),
            Arguments.of("MaxKey()", MaxKey()),
            Arguments.of("ObjectId(\"65aa00000000000000000001\")", ObjectId("65aa00000000000000000001")),
        )
    }

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        execute("local.getCollection('$COLLECTION').drop()")
    }

    @AfterEach
    fun tearDown() {
        con.close()
    }

    @ParameterizedTest
    @MethodSource("storedValues")
    fun `a type helper stores its value with its BSON type`(
        expression: String,
        expectedValue: Any,
    ) {
        execute("local.$COLLECTION.insertOne({_id: 1, v: $expression})")

        val storedValue: Any? = storedValue()

        assertThat(storedValue).isInstanceOf(expectedValue.javaClass).isEqualTo(expectedValue)
    }

    @Test
    fun `ObjectId without an argument stores a new ObjectId`() {
        execute("local.$COLLECTION.insertOne({_id: 1, v: ObjectId()})")

        assertThat(storedValue()).isInstanceOf(ObjectId::class.java)
    }

    private fun storedValue(): Any? {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery("local.$COLLECTION.find({_id: 1})")
            assertThat(resultSet.next()).`as`("the inserted document").isTrue()
            return (resultSet.getObject(1) as Document)["v"]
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
