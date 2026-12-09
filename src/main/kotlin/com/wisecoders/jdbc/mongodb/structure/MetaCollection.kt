package com.wisecoders.jdbc.mongodb.structure

import com.mongodb.client.MongoCursor
import com.wisecoders.common_lib.common_slf4j.slf4jLogger
import com.wisecoders.jdbc.mongodb.ScanStrategy
import com.wisecoders.jdbc.mongodb.wrappers.WrappedFindIterable
import com.wisecoders.jdbc.mongodb.wrappers.WrappedMongoCollection
import org.bson.Document
import org.slf4j.Logger

/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en), copyright [Wise Coders GmbH](https://wisecoders.com), used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
class MetaCollection(
    val metaDatabase: MetaDatabase,
    name: String?,
    val isVirtual: Boolean,
) : MetaObject(null, name) {

    val metaIndexes: MutableList<MetaIndex> = ArrayList()

    fun createMetaIndex(
        name: String,
        pk: Boolean,
        unique: Boolean,
    ): MetaIndex {
        val index = MetaIndex(this, name, pk, unique)
        metaIndexes.add(index)
        return index
    }

    fun scanDocumentsAndIndexes(
        mongoCollection: WrappedMongoCollection<*>,
        strategy: ScanStrategy,
        sortFields: Boolean,
        scanIndexes: Boolean,
    ): MetaCollection {
        scanDocuments(mongoCollection, strategy, sortFields)
        if (scanIndexes) {
            scanIndexes(mongoCollection)
        }
        return this
    }

    private fun scanDocuments(
        mongoCollection: WrappedMongoCollection<*>,
        strategy: ScanStrategy,
        sortFields: Boolean,
    ) {
        val scanStartTime = System.currentTimeMillis()
        var cnt = scan(mongoCollection, strategy, true, sortFields)
        if (fieldCount < 400 && cnt == strategy.SCAN_COUNT && strategy != ScanStrategy.full) {
            cnt += scan(mongoCollection, strategy, false, sortFields)
        }
        LOGGER.atInfo().setMessage(
            """Scanned $mongoCollection $cnt documents, $fieldCount fields in ${System.currentTimeMillis() - scanStartTime}ms"""
        ).log()

    }

    private fun scan(
        mongoCollection: WrappedMongoCollection<*>,
        strategy: ScanStrategy,
        directionUp: Boolean,
        sortFields: Boolean,
    ): Long {
        var cnt: Long = 0
        val findIterable: WrappedFindIterable<*> =
            mongoCollection.find().sort("{_id:" + (if (directionUp) "1" else "-1") + "}")
        if (strategy != ScanStrategy.full) {
            findIterable.limit(strategy.SCAN_COUNT.toInt())
        }
        findIterable.iterator().use { cursor: MongoCursor<*> ->
            while (cursor.hasNext() && cnt < strategy.SCAN_COUNT) {
                scanDocument(cursor.next(), sortFields, 0)
                cnt++
            }
        }
        return cnt
    }

    init {
        typeName = "object"
        javaType = TYPE_OBJECT
        val idField = MetaField(this, "_id")
        idField.isMandatory = true
        // MongoDB gives a document without an _id an ObjectId, so that is the type of an _id that no document shows
        idField.typeNameWhenNoneObserved = "objectId"
        addField(idField, sortFields = false)
        val pkId = createMetaIndex(PRIMARY_KEY_NAME, pk = true, unique = false)
        pkId.addColumn(idField, keyValue = 1)
    }

    /** Points the indexes at [replacement], a field that took the place of [replaced] under the same name. */
    internal fun replaceInIndexes(
        replaced: MetaField,
        replacement: MetaField,
    ) {
        for (index: MetaIndex in metaIndexes) {
            index.columns.replaceAll { column: MetaIndexColumn ->
                if (column.field === replaced) {
                    column.copy(field = replacement)
                } else {
                    column
                }
            }
        }
    }

    fun scanIndexes(mongoCollection: WrappedMongoCollection<*>) {
        try {
            scanIndexes(mongoCollection.listIndexes())
        } catch (ex: Throwable) {
            LOGGER.atError().setMessage(
                "Error in discover indexes $nameWithPath. "
            ).setCause(ex).log()
        }
    }

    /** Adds the indexes of [indexDocuments], each an index document as `listIndexes` returns it. */
    internal fun scanIndexes(indexDocuments: Iterable<Map<*, *>>) {
        for (indexDocument: Map<*, *> in indexDocuments) {
            scanIndex(indexDocument)
        }
    }

    private fun scanIndex(indexDocument: Map<*, *>) {
        val indexName: String = indexDocument[KEY_NAME].toString()
        val key: Map<*, *> = indexDocument[KEY_KEY] as? Map<*, *> ?: return
        // The init block already holds the primary key, on the _id field that the document scan keeps up to date
        if (indexName == PRIMARY_KEY_NAME) {
            return
        }
        val metaIndex: MetaIndex = createMetaIndex(
            name = indexName,
            pk = false,
            unique = true == indexDocument[KEY_UNIQUE],
        )
        // The key stays among the options: it holds the kind of each key, and each path as the server wrote it, such
        // as a wildcard's attrs.$** or a text index's _fts, which the index's columns cannot show
        metaIndex.options = Document().apply {
            for ((option: Any?, value: Any?) in indexDocument) {
                if (option.toString() !in NOT_OPTIONS) {
                    put(option.toString(), value)
                }
            }
        }
        for ((path: String, keyValue: Any) in indexedPaths(indexDocument, key)) {
            val field: MetaField? = findFieldByPath(path)
            if (field == null) {
                LOGGER.atDebug().setMessage {
                    "Index '$indexName' of collection $nameWithPath indexes '$path', which no scanned document holds"
                }.log()
            } else {
                metaIndex.addColumn(field, keyValue)
            }
        }
    }

    /** The paths of the fields that an index covers, in key order, each with the value of its key. */
    private fun indexedPaths(
        indexDocument: Map<*, *>,
        key: Map<*, *>,
    ): List<Pair<String, Any>> {
        val paths: MutableList<Pair<String, Any>> = ArrayList()
        for ((keyPath: Any?, keyValue: Any?) in key) {
            when (keyPath) {
                // A text index's key holds _fts and _ftsx in place of the fields it covers, which are its weights' keys
                TEXT_INDEX_KEY -> {
                    val weights: Map<*, *> = indexDocument[KEY_WEIGHTS] as? Map<*, *> ?: emptyMap<Any, Any>()
                    for (weightedPath: Any? in weights.keys) {
                        paths.add(weightedPath.toString() to TEXT_INDEX_KIND)
                    }
                }

                TEXT_INDEX_TERMS_KEY -> {}

                // A wildcard key covers everything under the field that it names
                else -> if (keyValue != null) {
                    paths.add(keyPath.toString().removeSuffix(WILDCARD_SUFFIX) to keyValue)
                }
            }
        }
        return paths
    }

    companion object {
        private val LOGGER: Logger = slf4jLogger()

        private const val PRIMARY_KEY_NAME = "_id_"

        private const val KEY_NAME = "name"
        private const val KEY_UNIQUE = "unique"
        private const val KEY_KEY = "key"
        private const val KEY_WEIGHTS = "weights"

        /** The entries of an index document that describe the document itself rather than how the index works. */
        private val NOT_OPTIONS: Set<String> = setOf("v", KEY_NAME, "ns")

        private const val TEXT_INDEX_KEY = "_fts"
        private const val TEXT_INDEX_TERMS_KEY = "_ftsx"
        private const val TEXT_INDEX_KIND = "text"
        private const val WILDCARD_SUFFIX = ".\$**"
    }
}
