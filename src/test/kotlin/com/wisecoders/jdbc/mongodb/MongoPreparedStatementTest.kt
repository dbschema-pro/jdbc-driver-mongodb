package com.wisecoders.jdbc.mongodb

import com.wisecoders.jdbc.mongodb.MongoPreparedStatement.CollectionReference
import java.sql.SQLException
import java.time.Instant
import java.util.Date
import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.bson.types.Decimal128
import org.bson.types.ObjectId
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class MongoPreparedStatementTest : WithAssertions {

    @Nested
    inner class ParseCollectionReference {

        @Test
        fun `database dot collection`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("mydb.orders"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `collection name may contain dots`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("mydb.system.profile"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "system.profile"))
        }

        @Test
        fun `getDatabase and getCollection calls`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("client.getDatabase('mydb').getCollection('orders')"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `getDatabase and getCollection calls with trailing text`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("client.getDatabase('mydb').getCollection('orders').x"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `getDatabase call with a plain collection name`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("client.getDatabase('mydb').orders"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `getCollection call reached over the database name`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("mydb.getCollection('my.orders')"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "my.orders"))
        }

        @Test
        fun `a reference without a database is not parsed`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("orders")).isNull()
        }
    }

    @Nested
    inner class DecodeExtendedJson {

        @Test
        fun `an oid wrapper becomes an ObjectId`() {
            val document: Document = decode(mapOf("id_ref" to mapOf("\$oid" to "507f1f77bcf86cd799439011")))

            assertThat(document["id_ref"]).isEqualTo(ObjectId("507f1f77bcf86cd799439011"))
        }

        @Test
        fun `a date wrapper holding an ISO string becomes a Date`() {
            val document: Document = decode(mapOf("when" to mapOf("\$date" to "2024-03-15T10:30:45.123Z")))

            assertThat(document["when"]).isEqualTo(Date.from(Instant.parse("2024-03-15T10:30:45.123Z")))
        }

        @Test
        fun `a date wrapper holding a numberLong becomes a Date`() {
            val document: Document =
                decode(mapOf("when" to mapOf("\$date" to mapOf("\$numberLong" to "1710498645123"))))

            assertThat(document["when"]).isEqualTo(Date(1710498645123L))
        }

        @Test
        fun `a numberDecimal wrapper becomes a Decimal128`() {
            val document: Document = decode(mapOf("dec" to mapOf("\$numberDecimal" to "19.99")))

            assertThat(document["dec"]).isEqualTo(Decimal128.parse("19.99"))
        }

        @Test
        fun `a numberLong wrapper becomes a Long`() {
            val document: Document = decode(mapOf("count" to mapOf("\$numberLong" to "5")))

            assertThat(document["count"]).isEqualTo(5L)
        }

        @Test
        fun `an oid wrapper as the _id becomes an ObjectId`() {
            val document: Document = decode(mapOf("_id" to mapOf("\$oid" to "507f1f77bcf86cd799439011")))

            assertThat(document["_id"]).isEqualTo(ObjectId("507f1f77bcf86cd799439011"))
        }

        @Test
        fun `a wrapper inside a nested document is decoded`() {
            val document: Document =
                decode(mapOf("owner" to mapOf("ref" to mapOf("\$oid" to "507f1f77bcf86cd799439011"))))

            assertThat(document.get("owner", Document::class.java)["ref"])
                .isEqualTo(ObjectId("507f1f77bcf86cd799439011"))
        }

        @Test
        fun `a wrapper inside a list is decoded`() {
            val document: Document =
                decode(mapOf("refs" to listOf(mapOf("\$oid" to "507f1f77bcf86cd799439011"), "plain")))

            assertThat(document["refs"] as List<*>).containsExactly(ObjectId("507f1f77bcf86cd799439011"), "plain")
        }

        @Test
        fun `a dollar key that names no Extended JSON type stays a document`() {
            val document: Document = decode(mapOf("data" to mapOf("\$foo" to 1)))

            assertThat(document["data"]).isEqualTo(Document("\$foo", 1))
        }

        @Test
        fun `a map with a dollar key beside other keys stays a document`() {
            val document: Document =
                decode(mapOf("data" to mapOf("\$oid" to "507f1f77bcf86cd799439011", "name" to "any name")))

            assertThat(document["data"])
                .isEqualTo(Document("\$oid", "507f1f77bcf86cd799439011").append("name", "any name"))
        }

        @Test
        fun `plain values and the order of the fields are kept`() {
            val document: Document = decode(linkedMapOf("name" to "Ann", "age" to 30, "note" to null))

            assertThat(document.toList()).containsExactly(
                "name" to "Ann",
                "age" to 30,
                "note" to null,
            )
        }

        @Test
        fun `a malformed wrapper is refused with the value it holds`() {
            assertThatThrownBy { decode(mapOf("id_ref" to mapOf("\$oid" to "not an object id"))) }
                .isInstanceOf(SQLException::class.java)
                .hasMessageContaining("not an object id")
        }
    }

    @Nested
    inner class WithDottedCollectionHint {

        @Test
        fun `reading a member of undefined gets the hint`() {
            val message = "TypeError: Cannot read property 'name' of undefined"

            assertThat(MongoPreparedStatement.withDottedCollectionHint(message))
                .isEqualTo("$message\n${MongoPreparedStatement.DOTTED_COLLECTION_HINT}")
        }

        @Test
        fun `any other error keeps its message`() {
            val message = "TypeError: not a function"

            assertThat(MongoPreparedStatement.withDottedCollectionHint(message)).isEqualTo(message)
        }

        @Test
        fun `an error without a message keeps no message`() {
            assertThat(MongoPreparedStatement.withDottedCollectionHint(null)).isNull()
        }
    }

    private fun decode(
        map: Map<String, Any?>,
    ): Document = MongoPreparedStatement.decodeExtendedJson(map) as Document
}
