package com.wisecoders.jdbc.mongodb.structure

import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class MetaCollectionValidatorTest : WithAssertions {

    @Nested
    inner class Id {

        @Test
        fun `a validator that lists _id keeps one _id field with the validator's type`() {
            val collection: MetaCollection = readValidator(
                """{bsonType: "object", properties: {_id: {bsonType: "string"}}}"""
            )

            assertThat(collection.fieldsNamed("_id")).hasSize(1)
            assertThat(collection.fieldNamed("_id").typeName).isEqualTo("string")
        }

        @Test
        fun `a validator that lists _id as a sub-document keeps one _id field that stays the primary key column`() {
            val collection: MetaCollection = readValidator(
                """{bsonType: "object", properties: {_id: {bsonType: "object", properties: {a: {bsonType: "int"}}}}}"""
            )

            assertThat(collection.fieldsNamed("_id")).hasSize(1)
            val idField: MetaField = collection.fieldNamed("_id")
            assertThat((idField as MetaObject).fields.map { child: MetaField -> child.name }).containsExactly("a")
            val primaryKey: MetaIndex = collection.metaIndexes.single { index: MetaIndex -> index.pk }
            assertThat(primaryKey.metaFields).containsExactly(idField)
        }

        @Test
        fun `_id stays mandatory when the validator lists it without requiring it`() {
            val collection: MetaCollection = readValidator(
                """{bsonType: "object", properties: {_id: {bsonType: "string"}}}"""
            )

            assertThat(collection.fieldNamed("_id").isMandatory).isTrue()
        }

        @Test
        fun `a validator that leaves _id out reports _id objectId`() {
            val collection: MetaCollection = readValidator(
                """{bsonType: "object", properties: {other: {bsonType: "string"}}}"""
            )

            assertThat(collection.fieldNamed("_id").typeName).isEqualTo("objectId")
        }
    }

    @Nested
    inner class PropertyType {

        @ParameterizedTest(name = "{0} reports {1}")
        @CsvSource(
            delimiter = '|',
            value = [
                "{}                                 | mixed",
                "{bsonType: ['int', 'string']}      | mixed",
                "{bsonType: ['int', 'null']}        | int",
                "{bsonType: ['null', 'int']}        | int",
                "{bsonType: ['int']}                | int",
                "{bsonType: 'int'}                  | int",
                "{bsonType: 'null'}                 | null",
                "{bsonType: ['null']}               | null",
                "{bsonType: 'array', items: {}}     | array[mixed]",
            ],
        )
        fun `a property reports the type that its bsonType allows`(
            definition: String,
            expectedType: String,
        ) {
            val collection: MetaCollection = readValidator(
                """{bsonType: "object", properties: {val: $definition}}"""
            )

            assertThat(collection.fieldNamed("val").typeName).isEqualTo(expectedType)
        }

        @Test
        fun `a property with properties and no bsonType reports object with its sub-fields`() {
            val collection: MetaCollection = readValidator(
                """{bsonType: "object", properties: {val: {properties: {a: {bsonType: "int"}}}}}"""
            )

            val field: MetaField = collection.fieldNamed("val")
            assertThat(field.typeName).isEqualTo("object")
            assertThat((field as MetaObject).fields.map { child: MetaField -> child.name }).containsExactly("a")
        }
    }

    private fun readValidator(
        jsonSchema: String,
    ): MetaCollection {
        val collection: MetaCollection = MetaDatabase("any_db").createMetaCollection("any_collection", isVirtual = false)
        collection.visitValidatorNode(name = null, mandatory = true, bsonDefinition = Document.parse(jsonSchema), sortFields = false)
        return collection
    }

    private fun MetaObject.fieldsNamed(
        name: String,
    ): List<MetaField> = fields.filter { field: MetaField -> field.name == name }

    private fun MetaObject.fieldNamed(
        name: String,
    ): MetaField = fieldsNamed(name).single()
}
