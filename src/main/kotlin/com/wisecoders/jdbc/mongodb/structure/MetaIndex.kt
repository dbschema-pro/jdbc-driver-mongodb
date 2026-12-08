package com.wisecoders.jdbc.mongodb.structure

import org.bson.Document


/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en), copyright [Wise Coders GmbH](https://wisecoders.com), used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
class MetaIndex internal constructor(
    private val metaMap: MetaObject,
    val name: String,
    val pk: Boolean,
    val unique: Boolean,
) {
    internal val columns: MutableList<MetaIndexColumn> = ArrayList()

    val metaFields: List<MetaField>
        get() = columns.map { column: MetaIndexColumn -> column.field }

    /** The index document as the server lists it, without its version and name; empty for an index that the driver made up. */
    var options: Document = Document()
        internal set

    internal fun addColumn(
        metaField: MetaField,
        keyValue: Any,
    ) {
        columns.add(MetaIndexColumn(field = metaField, keyValue = keyValue))
    }
}

/**
 * One field of an index, with the value that the index's key holds for it: `1` or `-1` for the direction, or the kind
 * of the index, such as `"text"`, `"2dsphere"` or `"hashed"`.
 */
internal data class MetaIndexColumn(
    val field: MetaField,
    val keyValue: Any,
) {
    /** MongoDB sorts a key descending where its value is a negative number. */
    val isDescending: Boolean
        get() = keyValue is Number && keyValue.toDouble() < 0
}
