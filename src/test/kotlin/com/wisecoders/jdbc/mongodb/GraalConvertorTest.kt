package com.wisecoders.jdbc.mongodb

import com.mongodb.BasicDBObject
import org.assertj.core.api.WithAssertions
import org.bson.BsonRegularExpression
import org.bson.types.ObjectId
import org.graalvm.polyglot.Context
import org.junit.jupiter.api.AfterEach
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

    /**
     * Each case hands a JS object literal to a Java method taking a `Map`, as the query editor's
     * statements do, so the values reach [GraalConvertor.convertMap] in the shape GraalJS gives them.
     */
    @Nested
    inner class ValuesFromJs {

        private val context: Context = Context.newBuilder("js").allowAllAccess(true).build()

        @AfterEach
        fun closeContext() {
            context.close()
        }

        @Test
        fun `a nested object with a key named 0 stays an object`() {
            val result = convertJs("""{doc:{"0":"a", name:"x"}}""")

            assertThat(result["doc"]).isEqualTo(mapOf("0" to "a", "name" to "x"))
        }

        @Test
        fun `a nested object keyed only by consecutive indexes stays an object`() {
            val result = convertJs("""{deep:{"0":"a", "1":"b"}}""")

            assertThat(result["deep"]).isEqualTo(mapOf("0" to "a", "1" to "b"))
        }

        @Test
        fun `an array keeps elements after a null instead of truncating`() {
            val result = convertJs("{tags:[1, null, 3]}")

            assertThat(result["tags"]).isEqualTo(listOf(1, null, 3))
        }

        @Test
        fun `a nested array stays an array instead of becoming a document`() {
            val result = convertJs("{matrix:[[1, 2]]}")

            assertThat(result["matrix"]).isEqualTo(listOf(listOf(1, 2)))
        }

        @Test
        fun `an object inside an array keeps its key named 0`() {
            val result = convertJs("""{docs:[{"0":"in-array", k:1}]}""")

            assertThat(result["docs"]).isEqualTo(listOf(mapOf("0" to "in-array", "k" to 1)))
        }

        @Test
        fun `an empty object stays an empty object`() {
            val result = convertJs("{e:{}}")

            assertThat(result["e"]).isEqualTo(emptyMap<String, Any?>())
        }

        private fun convertJs(
            jsObject: String,
        ): Map<String, Any?> {
            val receiver = MapReceiver()
            context.getBindings("js").putMember("receiver", receiver)
            context.eval("js", "receiver.receive($jsObject)")
            return receiver.converted
        }
    }

    @Nested
    inner class RegularExpressionsFromJs {

        private val context: Context = Context.newBuilder("js").allowAllAccess(true).build()

        @AfterEach
        fun closeContext() {
            context.close()
        }

        @Test
        fun `a regular expression literal keeps its pattern and flags`() {
            val result = convertJs("{r:/ab+c/i}")

            assertThat(result["r"]).isEqualTo(BsonRegularExpression("ab+c", "i"))
        }

        @Test
        fun `a regular expression drops the JS-only flags that MongoDB rejects`() {
            val result = convertJs("{r:/ab+c/gimsy}")

            assertThat(result["r"]).isEqualTo(BsonRegularExpression("ab+c", "ims"))
        }

        @Test
        fun `a regular expression inside a filter operator keeps its pattern`() {
            val result = convertJs("{s:{\$not:/ab+c/}}")

            assertThat(result["s"]).isEqualTo(mapOf("\$not" to BsonRegularExpression("ab+c", "")))
        }

        @Test
        fun `a regular expression inside an array keeps its pattern`() {
            val result = convertJs("{s:{\$in:[/^x/, /bb/]}}")

            assertThat(result["s"]).isEqualTo(
                mapOf("\$in" to listOf(BsonRegularExpression("^x", ""), BsonRegularExpression("bb", ""))),
            )
        }

        @Test
        fun `a regular expression as the whole filter is rejected instead of matching everything`() {
            val receiver = MapReceiver()
            context.getBindings("js").putMember("receiver", receiver)

            assertThatThrownBy { context.eval("js", "receiver.receiveFilter(/^a/)") }
                .hasMessageContaining("regular expression")
        }

        private fun convertJs(
            jsObject: String,
        ): Map<String, Any?> {
            val receiver = MapReceiver()
            context.getBindings("js").putMember("receiver", receiver)
            context.eval("js", "receiver.receive($jsObject)")
            return receiver.converted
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

    class MapReceiver {
        lateinit var converted: Map<String, Any?>

        fun receive(
            document: Map<*, *>,
        ) {
            converted = GraalConvertor.convertMap(document)
        }

        fun receiveFilter(
            filter: Map<*, *>,
        ) {
            GraalConvertor.toBson(filter)
        }
    }
}
