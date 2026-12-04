package com.wisecoders.jdbc.mongodb

import com.mongodb.BasicDBObject
import org.assertj.core.api.WithAssertions
import org.bson.types.ObjectId
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class GraalConvertorTest : WithAssertions {

    @Nested
    inner class NullValues {

        @Test
        fun `a null value survives the conversion`() {
            val result = GraalConvertor.convertMap(mapOf("deletedAt" to null))

            assertThat(result).containsEntry("deletedAt", null)
        }

        @Test
        fun `a filter on a null value keeps the field instead of matching everything`() {
            val filter = GraalConvertor.toBson(mapOf("deletedAt" to null)) as BasicDBObject

            assertThat(filter).containsEntry("deletedAt", null)
        }

        @Test
        fun `a nested null value survives the conversion`() {
            val update = GraalConvertor.toBson(mapOf("\$set" to mapOf("comment" to null))) as BasicDBObject

            @Suppress("UNCHECKED_CAST")
            val setDocument = update["\$set"] as Map<String, Any?>
            assertThat(setDocument).containsEntry("comment", null)
        }
    }

    @Nested
    inner class Arrays {

        @Test
        fun `an array keeps elements after a null instead of truncating`() {
            val result = GraalConvertor.convertMap(mapOf("tags" to mapOf("0" to 1, "1" to null, "2" to 3)))

            assertThat(result["tags"]).isEqualTo(listOf(1, null, 3))
        }

        @Test
        fun `a nested array stays an array instead of becoming a document`() {
            val result = GraalConvertor.convertMap(mapOf("matrix" to mapOf("0" to mapOf("0" to 1, "1" to 2))))

            assertThat(result["matrix"]).isEqualTo(listOf(listOf(1, 2)))
        }

        @Test
        fun `an array of documents converts each element`() {
            val result = GraalConvertor.convertMap(mapOf("items" to mapOf("0" to mapOf("name" to "first"))))

            assertThat(result["items"]).isEqualTo(listOf(mapOf("name" to "first")))
        }
    }

    @Nested
    inner class StringIds {

        @Test
        fun `a 24 character hex id string stays a string like in mongosh`() {
            val result = GraalConvertor.convertMap(mapOf("_id" to "5facdca7fea0441ab001f51d"))

            assertThat(result).containsEntry("_id", "5facdca7fea0441ab001f51d")
        }

        @Test
        fun `a nested 24 character hex id string stays a string`() {
            val result = GraalConvertor.convertMap(mapOf("ref" to mapOf("_id" to "abcdefabcdefabcdefabcdef")))

            assertThat(result["ref"]).isEqualTo(mapOf("_id" to "abcdefabcdefabcdefabcdef"))
        }

        @Test
        fun `an ObjectId id stays an ObjectId`() {
            val id = ObjectId("5facdca7fea0441ab001f51d")

            val result = GraalConvertor.convertMap(mapOf("_id" to id))

            assertThat(result).containsEntry("_id", id)
        }

        @Test
        fun `a short hex id string stays a string instead of crashing`() {
            val result = GraalConvertor.convertMap(mapOf("_id" to "beef"))

            assertThat(result).containsEntry("_id", "beef")
        }

        @Test
        fun `a non hex id string stays a string`() {
            val result = GraalConvertor.convertMap(mapOf("_id" to "user-42"))

            assertThat(result).containsEntry("_id", "user-42")
        }
    }
}
