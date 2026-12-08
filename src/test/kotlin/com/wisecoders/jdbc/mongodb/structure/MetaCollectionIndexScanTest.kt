package com.wisecoders.jdbc.mongodb.structure

import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class MetaCollectionIndexScanTest : WithAssertions {

    @ParameterizedTest(name = "key {0} indexes {1}")
    @CsvSource(
        "attrs.\$**, attrs",
        "attrs.color, attrs.color",
        "a, a",
    )
    fun `an index key indexes the field at exactly its path, not a field whose name starts the path`(
        keyPath: String,
        expectedField: String,
    ) {
        val collection: MetaCollection = scan(Document("a", 1).append("attrs", Document("color", "red")))

        collection.scanIndexes(listOf(index(name = "any_index", key = Document(keyPath, 1))))

        assertThat(collection.indexNamed("any_index").metaFields.map { field: MetaField -> field.nameWithPath })
            .containsExactly(expectedField)
    }

    @Test
    fun `an index key with a dot indexes a sub-document's field, not a field whose name holds the dot`() {
        val collection: MetaCollection = scan(Document("a.b", 1))

        collection.scanIndexes(listOf(index(name = "any_index", key = Document("a.b", 1))))

        assertThat(collection.indexNamed("any_index").metaFields).isEmpty()
    }

    @Test
    fun `a text index lists the fields of its weights`() {
        val collection: MetaCollection = scan(Document("text", "any text"))

        collection.scanIndexes(
            listOf(
                index(name = "text_idx", key = Document("_fts", "text").append("_ftsx", 1))
                    .append("weights", Document("text", 1))
            )
        )

        assertThat(collection.indexNamed("text_idx").metaFields.map { field: MetaField -> field.nameWithPath })
            .containsExactly("text")
    }

    @Test
    fun `a compound text index keeps its other keys around the fields of its weights`() {
        val collection: MetaCollection = scan(Document("a", 1).append("text", "any text").append("z", 1))

        collection.scanIndexes(
            listOf(
                index(name = "text_idx", key = Document("a", 1).append("_fts", "text").append("_ftsx", 1).append("z", 1))
                    .append("weights", Document("text", 1))
            )
        )

        assertThat(collection.indexNamed("text_idx").metaFields.map { field: MetaField -> field.nameWithPath })
            .containsExactly("a", "text", "z")
    }

    @Test
    fun `an index named id_ is not the primary key`() {
        val collection: MetaCollection = scan(Document("a", 1))

        collection.scanIndexes(listOf(index(name = "id_", key = Document("a", 1))))

        assertThat(collection.indexNamed("id_").pk).isFalse()
    }

    @Test
    fun `the server's _id_ index leaves one primary key`() {
        val collection: MetaCollection = scan(Document("_id", 1))

        collection.scanIndexes(listOf(index(name = "_id_", key = Document("_id", 1))))

        assertThat(collection.metaIndexes.filter { index: MetaIndex -> index.name == "_id_" }).hasSize(1)
    }

    private fun scan(vararg documents: Document): MetaCollection {
        val collection = MetaCollection(MetaDatabase("any_db"), "any_collection", isVirtual = false)
        for (document: Document in documents) {
            collection.scanDocument(document, sortFields = false, level = 0)
        }
        return collection
    }

    /** An index document as `listIndexes` returns it. */
    private fun index(
        name: String,
        key: Document,
    ): Document = Document("v", 2).append("key", key).append("name", name)

    private fun MetaCollection.indexNamed(name: String): MetaIndex =
        metaIndexes.single { index: MetaIndex -> index.name == name }
}
