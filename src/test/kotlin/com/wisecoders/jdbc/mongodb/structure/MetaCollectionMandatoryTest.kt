package com.wisecoders.jdbc.mongodb.structure

import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

/**
 * A field is mandatory when every document that its own object scanned holds it: for a field under a sub-document,
 * every document whose parent holds that sub-document; for a field under an array of sub-documents, every element.
 */
class MetaCollectionMandatoryTest : WithAssertions {

    companion object {
        @JvmStatic
        fun scansAndTheirMandatoryFlags(): List<Arguments> = listOf(
            Arguments.of(
                "a field in every document",
                listOf(Document("a", 1), Document("a", 2)),
                "a",
                true,
            ),
            Arguments.of(
                "a field in the first document only",
                listOf(Document("a", 1), Document("b", 1)),
                "a",
                false,
            ),
            Arguments.of(
                "a field in every document but the first",
                listOf(Document("b", 1), Document("a", 1), Document("a", 2)),
                "a",
                false,
            ),
            Arguments.of(
                "a field in every element of an array of sub-documents",
                listOf(Document("arr", listOf(Document("x", 1), Document("x", 2)))),
                "arr.x",
                true,
            ),
            Arguments.of(
                "a field in one element of an array of sub-documents",
                listOf(Document("arr", listOf(Document("x", 1), Document("y", 2)))),
                "arr.x",
                false,
            ),
            Arguments.of(
                "a field in every sub-document, under a sub-document that one document lacks",
                listOf(Document("s", Document("x", 1)), Document("other", 1), Document("s", Document("x", 2))),
                "s.x",
                true,
            ),
            Arguments.of(
                "a sub-document that one document lacks",
                listOf(Document("s", Document("x", 1)), Document("other", 1), Document("s", Document("x", 2))),
                "s",
                false,
            ),
        )
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scansAndTheirMandatoryFlags")
    fun `a field is mandatory when every document that its object scanned holds it`(
        case: String,
        documents: List<Document>,
        path: String,
        expectedMandatory: Boolean,
    ) {
        val collection: MetaCollection = scan(documents)

        assertThat(collection.findFieldByPath(path)?.isMandatory).`as`(case).isEqualTo(expectedMandatory)
    }

    @Test
    fun `a scan of many sparse field names keeps one field per name and the mandatory flags`() {
        val documents: List<Document> = (0 until 20_000).map { row: Int ->
            Document("_id", row)
                .append("f_${row % 2_000}", 1)
                .append("g_${(7 * row) % 2_000}", 1)
                .append("common", 1)
        }

        val startTime: Long = System.nanoTime()
        val collection: MetaCollection = scan(documents)
        println("Scanned 20,000 sparse documents in ${(System.nanoTime() - startTime) / 1_000_000} ms")

        assertThat(collection.fields).hasSize(4_002)
        assertThat(collection.findFieldByPath("common")?.isMandatory).isTrue()
        assertThat(collection.findFieldByPath("_id")?.isMandatory).isTrue()
        // the first document holds f_0, so only the documents after it can make it optional
        assertThat(collection.findFieldByPath("f_0")?.isMandatory).isFalse()
    }

    private fun scan(documents: List<Document>): MetaCollection {
        val collection = MetaCollection(MetaDatabase("any_db"), "any_collection", isVirtual = false)
        for (document: Document in documents) {
            collection.scanDocument(document, sortFields = false, level = 0)
        }
        return collection
    }
}
