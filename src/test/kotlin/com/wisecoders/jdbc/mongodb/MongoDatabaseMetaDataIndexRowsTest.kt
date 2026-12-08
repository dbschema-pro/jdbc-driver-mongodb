package com.wisecoders.jdbc.mongodb

import com.wisecoders.jdbc.mongodb.structure.MetaCollection
import com.wisecoders.jdbc.mongodb.structure.MetaDatabase
import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class MongoDatabaseMetaDataIndexRowsTest : WithAssertions {

    @Nested
    inner class IndexInfo {

        @Test
        fun `a compound index numbers its columns from 1 and marks a descending key D`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("a", 1).append("b", 1),
                index(name = "compound_a_b", key = Document("a", 1).append("b", -1)),
            )

            val rows: List<List<String?>> = MongoDatabaseMetaData.indexInfoRows(collection, uniqueOnly = false)

            assertThat(rows.map { row: List<String?> -> row.indexInfo("COLUMN_NAME") }).containsExactly("a", "b")
            assertThat(rows.map { row: List<String?> -> row.indexInfo("ORDINAL_POSITION") }).containsExactly("1", "2")
            assertThat(rows.map { row: List<String?> -> row.indexInfo("ASC_OR_DESC") }).containsExactly("A", "D")
        }

        @Test
        fun `INDEX_OPTIONS holds the index document without its version and name`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("created", 1),
                index(name = "ttl_created", key = Document("created", 1)).append("expireAfterSeconds", 3600),
            )

            val row: List<String?> = MongoDatabaseMetaData.indexInfoRows(collection, uniqueOnly = false).single()

            val options: Document = Document.parse(row.indexInfo("INDEX_OPTIONS"))
            assertThat(options).containsEntry("expireAfterSeconds", 3600)
            assertThat(options).containsEntry("key", Document("created", 1))
            assertThat(options).doesNotContainKeys("v", "name")
        }

        @Test
        fun `the catalog and the index qualifier are the database`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("a", 1),
                index(name = "any_index", key = Document("a", 1)),
                databaseName = "qa_types",
            )

            val row: List<String?> = MongoDatabaseMetaData.indexInfoRows(collection, uniqueOnly = false).single()

            assertThat(row.indexInfo("TABLE_CAT")).isEqualTo("qa_types")
            assertThat(row.indexInfo("INDEX_QUALIFIER")).isEqualTo("qa_types")
        }

        @Test
        fun `asked for unique indexes only, it leaves out the others`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("a", 1).append("email", "any email"),
                index(name = "plain_a", key = Document("a", 1)),
                index(name = "unique_email", key = Document("email", 1)).append("unique", true),
            )

            val rows: List<List<String?>> = MongoDatabaseMetaData.indexInfoRows(collection, uniqueOnly = true)

            assertThat(rows.map { row: List<String?> -> row.indexInfo("INDEX_NAME") }).containsExactly("unique_email")
        }

        @Test
        fun `asked for every index, it lists the unique and the others`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("a", 1).append("email", "any email"),
                index(name = "plain_a", key = Document("a", 1)),
                index(name = "unique_email", key = Document("email", 1)).append("unique", true),
            )

            val rows: List<List<String?>> = MongoDatabaseMetaData.indexInfoRows(collection, uniqueOnly = false)

            assertThat(rows.map { row: List<String?> -> row.indexInfo("INDEX_NAME") })
                .containsExactly("plain_a", "unique_email")
        }
    }

    @Nested
    inner class PrimaryKey {

        @Test
        fun `the primary key is _id once, at position 1`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("_id", 1),
                index(name = "_id_", key = Document("_id", 1)),
            )

            val rows: List<List<String?>> = MongoDatabaseMetaData.primaryKeyRows(collection)

            assertThat(rows.map { row: List<String?> -> row.primaryKey("COLUMN_NAME") }).containsExactly("_id")
            assertThat(rows.map { row: List<String?> -> row.primaryKey("KEY_SEQ") }).containsExactly("1")
        }

        @Test
        fun `the catalog is the database`() {
            val collection: MetaCollection = collectionWithIndexes(
                Document("_id", 1),
                databaseName = "qa_types",
            )

            val row: List<String?> = MongoDatabaseMetaData.primaryKeyRows(collection).single()

            assertThat(row.primaryKey("TABLE_CAT")).isEqualTo("qa_types")
        }
    }

    private fun collectionWithIndexes(
        document: Document,
        vararg indexes: Document,
        databaseName: String = "any_db",
    ): MetaCollection {
        val collection = MetaCollection(MetaDatabase(databaseName), "any_collection", isVirtual = false)
        collection.scanDocument(document, sortFields = false, level = 0)
        collection.scanIndexes(indexes.toList())
        return collection
    }

    /** An index document as `listIndexes` returns it. */
    private fun index(
        name: String,
        key: Document,
    ): Document = Document("v", 2).append("key", key).append("name", name)

    private fun List<String?>.indexInfo(column: String): String? =
        valueOf(column, MongoDatabaseMetaData.INDEX_INFO_COLUMNS)

    private fun List<String?>.primaryKey(column: String): String? =
        valueOf(column, MongoDatabaseMetaData.PRIMARY_KEY_COLUMNS)

    private fun List<String?>.valueOf(
        column: String,
        columns: List<String>,
    ): String? {
        val position: Int = columns.indexOf(column)
        require(position >= 0) { "the metadata result set has no column $column, only $columns" }
        return this[position]
    }
}
