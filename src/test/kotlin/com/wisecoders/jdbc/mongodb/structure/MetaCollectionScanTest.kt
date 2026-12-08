package com.wisecoders.jdbc.mongodb.structure

import java.util.Date
import java.util.UUID
import org.assertj.core.api.WithAssertions
import org.bson.BsonRegularExpression
import org.bson.BsonTimestamp
import org.bson.Document
import org.bson.types.Binary
import org.bson.types.Code
import org.bson.types.CodeWithScope
import org.bson.types.Decimal128
import org.bson.types.MaxKey
import org.bson.types.MinKey
import org.bson.types.ObjectId
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

class MetaCollectionScanTest : WithAssertions {

    companion object {
        @JvmStatic
        fun valuesAndTheirBsonTypes(): List<Arguments> = listOf(
            Arguments.of(1, "int"),
            Arguments.of(1L, "long"),
            Arguments.of(1.5, "double"),
            Arguments.of(Decimal128.parse("1.5"), "decimal"),
            Arguments.of("text", "string"),
            Arguments.of(true, "bool"),
            Arguments.of(Date(0), "date"),
            Arguments.of(ObjectId("0123456789abcdef01234567"), "objectId"),
            Arguments.of(Binary(byteArrayOf(1)), "binData"),
            Arguments.of(UUID(0, 1), "binData"),
            Arguments.of(BsonRegularExpression("a.*"), "regex"),
            Arguments.of(BsonTimestamp(1, 1), "timestamp"),
            Arguments.of(Code("x"), "javascript"),
            Arguments.of(CodeWithScope("x", Document()), "javascriptWithScope"),
            Arguments.of(MinKey(), "minKey"),
            Arguments.of(MaxKey(), "maxKey"),
        )

        @JvmStatic
        fun idValuesAndTheirBsonTypes(): List<Arguments> = listOf(
            Arguments.of(1, "int"),
            Arguments.of("an id", "string"),
            Arguments.of(UUID(0, 1), "binData"),
        )
    }

    @Nested
    inner class SingleType {

        @ParameterizedTest(name = "{0} reports {1}")
        @MethodSource("com.wisecoders.jdbc.mongodb.structure.MetaCollectionScanTest#valuesAndTheirBsonTypes")
        fun `a field holding one BSON type reports MongoDB's name for it`(
            value: Any,
            expectedType: String,
        ) {
            val collection: MetaCollection = scan(Document("val", value))

            assertThat(collection.fieldNamed("val").typeName).isEqualTo(expectedType)
        }

        @Test
        fun `a field that is null in every document reports null`() {
            val collection: MetaCollection = scan(Document("val", null), Document("val", null))

            assertThat(collection.fieldNamed("val").typeName).isEqualTo("null")
        }

        @Test
        fun `a null value leaves the type of the other values alone`() {
            val collection: MetaCollection = scan(Document("val", 1), Document("val", null))

            assertThat(collection.fieldNamed("val").typeName).isEqualTo("int")
        }

        @Test
        fun `a field holding arrays of ints reports array of int`() {
            val collection: MetaCollection = scan(Document("val", listOf(1, 2)))

            assertThat(collection.fieldNamed("val").typeName).isEqualTo("array[int]")
        }
    }

    @Nested
    inner class SeveralTypes {

        @Test
        fun `a field holding an int in one document and a string in another reports mixed`() {
            val collection: MetaCollection = scan(
                Document("_id", 1).append("val", 1),
                Document("_id", 2).append("val", "one"),
            )

            assertThat(collection.fieldsNamed("val")).hasSize(1)
            assertThat(collection.fieldNamed("val").typeName).isEqualTo("mixed")
        }

        @Test
        fun `an int and a double report number`() {
            val collection: MetaCollection = scan(Document("temp", 20), Document("temp", 20.5))

            assertThat(collection.fieldNamed("temp").typeName).isEqualTo("number")
        }

        @Test
        fun `an int, a long, a double and a decimal report number`() {
            val collection: MetaCollection = scan(
                Document("val", 1),
                Document("val", 2L),
                Document("val", 3.5),
                Document("val", Decimal128.parse("4.5")),
            )

            assertThat(collection.fieldNamed("val").typeName).isEqualTo("number")
        }

        @Test
        fun `a number and a string report mixed`() {
            val collection: MetaCollection = scan(Document("val", 20), Document("val", 20.5), Document("val", "x"))

            assertThat(collection.fieldNamed("val").typeName).isEqualTo("mixed")
        }

        @Test
        fun `a scalar and an array keep one field that reports mixed`() {
            val collection: MetaCollection = scan(Document("val", 1), Document("val", listOf(1, 2)))

            assertThat(collection.fieldsNamed("val")).hasSize(1)
            assertThat(collection.fieldNamed("val").typeName).isEqualTo("mixed")
        }
    }

    @Nested
    inner class ScalarAndSubDocument {

        @Test
        fun `a field holding a scalar and a sub-document keeps one field with the sub-document's children`() {
            val collection: MetaCollection = scan(
                Document("val", 1),
                Document("val", Document("nested", 1)),
            )

            assertThat(collection.fieldsNamed("val")).hasSize(1)
            val field: MetaField = collection.fieldNamed("val")
            assertThat(field).isInstanceOf(MetaObject::class.java)
            assertThat((field as MetaObject).fields.map { child: MetaField -> child.name }).containsExactly("nested")
            assertThat(field.typeName).isEqualTo("mixed")
        }

        @Test
        fun `a sub-document seen before a scalar keeps one field with the sub-document's children`() {
            val collection: MetaCollection = scan(
                Document("val", Document("nested", 1)),
                Document("val", 1),
            )

            assertThat(collection.fieldsNamed("val")).hasSize(1)
            val field: MetaField = collection.fieldNamed("val")
            assertThat((field as MetaObject).fields.map { child: MetaField -> child.name }).containsExactly("nested")
            assertThat(field.typeName).isEqualTo("mixed")
        }

        @Test
        fun `a field holding only sub-documents reports object`() {
            val collection: MetaCollection = scan(Document("val", Document("nested", 1)))

            assertThat(collection.fieldNamed("val").typeName).isEqualTo("object")
        }

        @Test
        fun `a field that the first document lacks stays optional after it turns into a sub-document`() {
            val collection: MetaCollection = scan(
                Document("other", 1),
                Document("val", 1),
                Document("val", Document("nested", 1)),
            )

            assertThat(collection.fieldNamed("val").isMandatory).isFalse()
        }

        @Test
        fun `an _id holding a scalar and a sub-document stays the primary key column`() {
            val collection: MetaCollection = scan(
                Document("_id", "a"),
                Document("_id", Document("compound", 1).append("key", 2)),
            )

            assertThat(collection.fieldsNamed("_id")).hasSize(1)
            val idField: MetaField = collection.fieldNamed("_id")
            val primaryKey: MetaIndex = collection.metaIndexes.single { index: MetaIndex -> index.pk }
            assertThat(primaryKey.metaFields).containsExactly(idField)
        }
    }

    @Nested
    inner class Id {

        @ParameterizedTest(name = "{0} reports {1}")
        @MethodSource("com.wisecoders.jdbc.mongodb.structure.MetaCollectionScanTest#idValuesAndTheirBsonTypes")
        fun `an _id that is not an ObjectId reports the type it holds`(
            id: Any,
            expectedType: String,
        ) {
            val collection: MetaCollection = scan(Document("_id", id))

            assertThat(collection.fieldNamed("_id").typeName).isEqualTo(expectedType)
        }

        @Test
        fun `an empty collection reports _id objectId`() {
            val collection: MetaCollection = scan()

            assertThat(collection.fieldNamed("_id").typeName).isEqualTo("objectId")
        }
    }

    private fun scan(vararg documents: Document): MetaCollection {
        val collection = MetaCollection(MetaDatabase("any_db"), "any_collection", isVirtual = false)
        for (document: Document in documents) {
            collection.scanDocument(document, sortFields = false, level = 0)
        }
        return collection
    }

    private fun MetaObject.fieldsNamed(name: String): List<MetaField> =
        fields.filter { field: MetaField -> field.name == name }

    private fun MetaObject.fieldNamed(name: String): MetaField = fieldsNamed(name).single()
}
