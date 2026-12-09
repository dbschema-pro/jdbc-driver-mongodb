package com.wisecoders.jdbc.mongodb.structure

import com.mongodb.DBRef
import com.wisecoders.jdbc.mongodb.Util
import java.sql.Types
import java.util.Date
import java.util.UUID
import org.bson.BsonDbPointer
import org.bson.BsonRegularExpression
import org.bson.BsonTimestamp
import org.bson.BsonUndefined
import org.bson.types.Binary
import org.bson.types.Code
import org.bson.types.CodeWithScope
import org.bson.types.Decimal128
import org.bson.types.MaxKey
import org.bson.types.MinKey
import org.bson.types.ObjectId
import org.bson.types.Symbol


/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en), copyright [Wise Coders GmbH](https://wisecoders.com), used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
open class MetaField internal constructor(
    @JvmField val parentObject: MetaObject?,
    name: String?,
) {
    companion object {
        // MongoDB's type alias "number" stands for exactly these
        private val NUMBER_TYPES: Set<String> = setOf("int", "long", "double", "decimal")

        private const val ARRAY_TYPE: String = "array"

        /**
         * MongoDB's alias for the BSON type of a value, as `$type` names it, for the classes that the Java driver
         * decodes a document's values into. A DBRef is a sub-document to MongoDB; it gets its own name here, so the
         * reference survives in the field's type.
         */
        private fun Any.bsonTypeName(): String = when (this) {
            is Int -> "int"
            is Long -> "long"
            is Double -> "double"
            is Decimal128 -> "decimal"
            is String -> "string"
            is Boolean -> "bool"
            is Date -> "date"
            is ObjectId -> "objectId"
            is Binary, is UUID -> "binData"
            is BsonRegularExpression -> "regex"
            is BsonTimestamp -> "timestamp"
            is CodeWithScope -> "javascriptWithScope"
            is Code -> "javascript"
            is Symbol -> "symbol"
            is MinKey -> "minKey"
            is MaxKey -> "maxKey"
            is BsonUndefined -> "undefined"
            is BsonDbPointer -> "dbPointer"
            is DBRef -> "dbRef"
            else -> javaClass.simpleName
        }
    }

    @JvmField
    val name: String = (name ?: "")

    /** The BSON type names seen in this field's values, in the order first seen. */
    internal val observedTypes: MutableSet<String> = LinkedHashSet()

    /** The type reported while no value with a type has been seen: a field that is null in every document. */
    internal var typeNameWhenNoneObserved: String = "null"

    var typeName: String? = null
        get() = field ?: typeNameFromObservedTypes()

    var javaType: Int = Int.MIN_VALUE
        get() {
            if (field != Int.MIN_VALUE) {
                return field
            }
            if (typeName?.startsWith(ARRAY_TYPE) == true) {
                return Types.ARRAY
            }
            return Util.getJavaType(typeName)
        }
    private var objectId: ObjectId? = null
    val references: MutableList<MetaReference> = ArrayList()
    var isMandatory: Boolean = true
    var options: String? = null
    var description: String? = null

    fun setObjectId(objectId: ObjectId?) {
        if (objectId != null) {
            this.objectId = objectId
        }
    }

    fun getObjectId(): ObjectId? {
        return objectId
    }

    val nameWithPath: String
        get() = (if (parentObject != null && parentObject !is MetaCollection) parentObject.nameWithPath + "." + name else name)

    val pkColumnName: String
        get() {
            var pkColumnName = name
            val idx = pkColumnName.lastIndexOf('.')
            if (idx > 0) {
                pkColumnName = pkColumnName.substring(idx + 1)
            }
            return pkColumnName
        }

    // The scan finds a reference once per document that shows it, and each would otherwise become a relationship
    fun createReferenceTo(pkCollection: MetaCollection): MetaReference {
        val existing: MetaReference? = references.firstOrNull { reference: MetaReference ->
            reference.pkCollection === pkCollection
        }
        if (existing != null) {
            return existing
        }
        val ifk = MetaReference(this, pkCollection)
        references.add(ifk)
        return ifk
    }

    open val metaCollection: MetaCollection
        get() {
            var _field : MetaField? = this
            while (_field !is MetaCollection) {
                _field = _field?.parentObject
            }
            return _field
        }

    open fun collectFieldsWithObjectId(unsolvedFields: MutableList<MetaField>) {
        if (objectId != null) {
            unsolvedFields.add(this)
        }
    }

    override fun toString(): String {
        return nameWithPath
    }

    fun addOption(options: String) {
        if (this.options == null) {
            this.options = options
        } else {
            this.options += ", $options"
        }
    }

    open val fieldCount: Int
        get() = 1

    /** Records the BSON type of a scalar value found in this field; a null value has none. */
    internal fun observe(
        value: Any?,
    ) {
        if (value != null) {
            observedTypes += value.bsonTypeName()
        }
    }

    /** Records a type that a scanned value has as a whole, such as `object` or `array[int]`. */
    internal fun observeType(
        typeName: String,
    ) {
        observedTypes += typeName
    }

    /** Copies what the scan learned about [other], a field that this one replaces under the same name. */
    internal fun takeOverScanOf(
        other: MetaField,
    ) {
        observedTypes += other.observedTypes
        typeNameWhenNoneObserved = other.typeNameWhenNoneObserved
        isMandatory = other.isMandatory
        setObjectId(other.objectId)
        for (reference: MetaReference in other.references) {
            createReferenceTo(reference.pkCollection)
        }
    }

    private fun typeNameFromObservedTypes(): String = when {
        observedTypes.isEmpty() -> typeNameWhenNoneObserved
        observedTypes.size == 1 -> observedTypes.first()
        NUMBER_TYPES.containsAll(observedTypes) -> "number"
        observedTypes.all { it.startsWith(ARRAY_TYPE) } -> ARRAY_TYPE
        else -> "mixed"
    }
}
