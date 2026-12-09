package com.wisecoders.jdbc.mongodb.structure

import com.google.gson.GsonBuilder
import com.mongodb.DBRef
import com.wisecoders.jdbc.mongodb.Util
import java.sql.Types
import org.bson.Document
import org.bson.types.ObjectId

/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en), copyright [Wise Coders GmbH](https://wisecoders.com), used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
open class MetaObject internal constructor(
    parentObject: MetaObject?,
    name: String?
) : MetaField(parentObject, name) {

    private val fieldList: MutableList<MetaField> = ArrayList()
    private val fieldsByName: MutableMap<String, MetaField> = HashMap()

    /**
     * The fields that no scanned document has shown to be optional yet. A document can clear only these, so the
     * check after each document walks them alone rather than every field that the collection has shown.
     */
    private val mandatoryCandidates: MutableList<MetaField> = ArrayList()

    val fields: List<MetaField>
        get() = fieldList

    private fun getField(name: String): MetaField? {
        return fieldsByName[name]
    }

    protected fun addField(
        field: MetaField,
        sortFields: Boolean,
    ) {
        if (sortFields) {
            val position: Int = fieldList.binarySearch(field, FIELDS_COMPARATOR)
            fieldList.add(if (position < 0) -(position + 1) else position, field)
        } else {
            fieldList.add(field)
        }
        fieldsByName[field.name] = field
        mandatoryCandidates.add(field)
    }

    /** The field of this name, created when there is none yet. */
    private fun createField(
        name: String?,
        sortFields: Boolean,
    ): MetaField {
        if (name != null) {
            val existing: MetaField? = getField(name)
            if (existing != null) {
                return existing
            }
        }
        val field = MetaField(this, name)
        addField(field, sortFields)
        return field
    }

    private fun createObjectField(
        name: String,
        mandatory: Boolean,
        sortFields: Boolean,
    ): MetaObject {
        val existing: MetaField? = getField(name)
        if (existing is MetaObject) {
            return existing
        }
        val json = MetaObject(this, name)
        json.typeName = "object"
        json.javaType = TYPE_OBJECT
        json.isMandatory = mandatory
        placeObjectField(json, existing, sortFields)
        return json
    }

    private fun createArrayField(
        name: String,
        typeName: String?,
        mandatoryIfNew: Boolean,
        sortFields: Boolean,
    ): MetaObject {
        val existing: MetaField? = getField(name)
        if (existing is MetaObject) {
            return existing
        }
        val json = MetaObject(this, name)
        json.typeName = typeName
        json.javaType = TYPE_ARRAY
        json.isMandatory = mandatoryIfNew
        placeObjectField(json, existing, sortFields)
        return json
    }

    /**
     * Adds [objectField], or puts it in the place of [replaced], a field of the same name that holds no sub-fields,
     * so the name keeps one field, and the indexes that hold [replaced] hold [objectField] instead.
     */
    private fun placeObjectField(
        objectField: MetaObject,
        replaced: MetaField?,
        sortFields: Boolean,
    ) {
        if (replaced == null) {
            addField(objectField, sortFields)
        } else {
            fieldList[fieldList.indexOf(replaced)] = objectField
            fieldsByName[objectField.name] = objectField
            mandatoryCandidates.remove(replaced)
            mandatoryCandidates.add(objectField)
            metaCollection.replaceInIndexes(replaced, objectField)
        }
    }

    override fun collectFieldsWithObjectId(unsolvedFields: MutableList<MetaField>) {
        super.collectFieldsWithObjectId(unsolvedFields)
        for (field in fields) {
            field.collectFieldsWithObjectId(unsolvedFields)
        }
    }

    /**
     * The field at [path], read the way MongoDB reads an index key: each dot steps into a sub-document. A field whose
     * own name holds a dot is never at a path.
     */
    fun findFieldByPath(path: String): MetaField? {
        var current: MetaObject = this
        val segments: List<String> = path.split('.')
        for ((position: Int, segment: String) in segments.withIndex()) {
            val field: MetaField = current.getField(segment) ?: return null
            if (position == segments.lastIndex) {
                return field
            }
            current = field as? MetaObject ?: return null
        }
        return null
    }


    fun visitValidatorNode(
        name: String?,
        mandatory: Boolean,
        bsonDefinition: Document,
        sortFields: Boolean
    ) {
        var enumValues: List<Any?>? = null
        try {
            enumValues = bsonDefinition.getList("enum", Any::class.java)
        } catch (ignore: Throwable) {
        }
        if (enumValues == null) {
            when (val bsonType = Util.getBsonType(bsonDefinition)) {
                "object" -> {
                    val intoObject = if (name != null) createObjectField(name, mandatory, sortFields) else this
                    intoObject.visitValidatorFields(
                        bsonDefinition["properties"] as Document?, bsonDefinition.getList(
                            "required",
                            String::class.java
                        ), sortFields
                    )
                    intoObject.description = bsonDefinition.getString("description")
                }

                "array" -> {
                    val itemsDefinition = bsonDefinition["items"] as Document?
                    if (itemsDefinition != null) {
                        val itemType = Util.getBsonType(itemsDefinition)

                        val intoObject = if (name != null) createArrayField(
                            name,
                            "array[$itemType]", mandatory, sortFields
                        ) else this
                        intoObject.description = bsonDefinition.getString("description")
                        val objDefinition = itemsDefinition["properties"] as Document?
                        if (objDefinition != null) {
                            intoObject.visitValidatorFields(
                                objDefinition, bsonDefinition.getList(
                                    "required",
                                    String::class.java
                                ), sortFields
                            )
                        }
                    } else if (bsonDefinition["properties"] != null) {
                        val intoObject =
                            if (name != null) createArrayField(name, "array[object]", mandatory, sortFields) else this
                        intoObject.visitValidatorFields(
                            bsonDefinition["properties"] as Document?, bsonDefinition.getList(
                                "required",
                                String::class.java
                            ), sortFields
                        )
                        intoObject.description = bsonDefinition.getString("description")
                    }
                }

                else -> {
                    val metaField = createField(name, sortFields)
                    metaField.typeName = bsonType
                    metaField.isMandatory = mandatory
                    metaField.description = bsonDefinition.getString("description")
                    if (bsonDefinition.containsKey("pattern")) metaField.addOption("pattern:'" + bsonDefinition["pattern"] + "'")
                    if (bsonDefinition.containsKey("minimum")) metaField.addOption("minimum:" + bsonDefinition["minimum"])
                    if (bsonDefinition.containsKey("maximum")) metaField.addOption("maximum:" + bsonDefinition["maximum"])
                }
            }
        } else {
            val field = createField(name, sortFields)
            field.typeName = "enum"
            field.javaType = Types.ARRAY
            field.isMandatory = mandatory
            var anEnum = GsonBuilder().create().toJson(
                bsonDefinition.getList(
                    "enum",
                    Any::class.java
                )
            )
            if (anEnum.startsWith("[") && anEnum.endsWith("]")) {
                anEnum = anEnum.substring(1, anEnum.length - 1)
            }
            field.addOption("enum:$anEnum")
            field.description = bsonDefinition.getString("description")
        }
    }


    private fun visitValidatorFields(
        document: Document?,
        requiredFields: List<String>?,
        sortFields: Boolean
    ) {
        if (document != null) {
            for ((key, value) in document) {
                if (value != null) {
                    // Every document holds an _id, whether or not the validator requires one
                    val isDocumentId: Boolean = this is MetaCollection && key == "_id"
                    val mandatory = isDocumentId || (requiredFields != null && requiredFields.contains(key))
                    visitValidatorNode(key, mandatory, value as Document, sortFields)
                }
            }
        }
    }


    private var isFirstDiscover = true

    internal fun scanDocument(
        objDocument: Any?,
        sortFields: Boolean,
        level: Int
    ) {
        if (level < DISCOVER_CHILD_CASCADE_DEEPNESS && objDocument is Map<*, *>) {
            for (key in objDocument.keys) {
                val name: String = key.toString()
                val value = objDocument[key]
                if (value is Map<*, *>) {
                    // "suburbs":[ { name: "Scarsdale" }, { name: "North Hills" } ] WOULD GENERATE SUB-ENTITIES 0,1,2,... FOR EACH LIST ENTRY. SKIP THIS
                    if (Util.allKeysAreNumbers(value)) {
                        val childrenMap: MetaObject = scannedObjectField(name, TYPE_ARRAY, sortFields)
                        childrenMap.observeType("array[int]")
                        for (subKey in value.keys) {
                            childrenMap.scanDocument(value[subKey], sortFields, level + 1)
                        }
                    } else {
                        val childrenMap: MetaObject = scannedObjectField(name, TYPE_OBJECT, sortFields)
                        childrenMap.observeType("object")
                        childrenMap.scanDocument(value, sortFields, level + 1)
                    }
                } else if (value is List<*>) {
                    val cls = Util.getListElementsClass(value)
                    if (cls == MutableMap::class.java) {
                        val subDocument: MetaObject = scannedObjectField(name, TYPE_ARRAY, sortFields)
                        subDocument.observeType("array[object]")
                        for (child in value) {
                            subDocument.scanDocument(child, sortFields, level + 1)
                        }
                    } else if (cls == null || cls == Any::class.java) {
                        scannedField(name, sortFields).observeType("array")
                    } else {
                        val field: MetaField = scannedField(name, sortFields)
                        field.observeType("array[" + cls.simpleName.lowercase() + "]")
                        if (value.isNotEmpty() && value[0] is ObjectId) {
                            field.setObjectId(value[0] as ObjectId?)
                        }
                    }
                } else {
                    val field: MetaField = scannedField(name, sortFields)
                    field.observe(value)
                    // VALUES WHICH ARE OBJECTID AND ARE NOT _id IN THE ROOT MAP
                    if (value is ObjectId && "_id" != field.nameWithPath) {
                        field.setObjectId(value)
                    }
                    if (value is DBRef) {
                        val targetCollection = metaCollection.metaDatabase.getMetaCollection(value.collectionName)
                        if (targetCollection != null) {
                            field.createReferenceTo(targetCollection)
                        }
                    }
                }
            }
            mandatoryCandidates.removeIf { field: MetaField ->
                if (!objDocument.containsKey(field.name)) {
                    field.isMandatory = false
                }
                !field.isMandatory
            }
        }
        isFirstDiscover = false
    }

    /** The field of this name that the scan records values in, created when no document has held it yet. */
    private fun scannedField(
        name: String,
        sortFields: Boolean,
    ): MetaField {
        val existing: MetaField? = getField(name)
        if (existing != null) {
            return existing
        }
        val field: MetaField = createField(name, sortFields)
        field.isMandatory = isFirstDiscover
        return field
    }

    /**
     * The field of this name that the scan records sub-documents in. A field that has held only scalars so far
     * turns into an object field in the same place, so the name keeps one field that holds both what the scalars
     * taught and the sub-documents' children.
     */
    private fun scannedObjectField(
        name: String,
        javaType: Int,
        sortFields: Boolean,
    ): MetaObject {
        val existing: MetaField? = getField(name)
        if (existing is MetaObject) {
            return existing
        }
        val objectField = MetaObject(this, name)
        objectField.javaType = javaType
        if (existing == null) {
            objectField.isMandatory = isFirstDiscover
        } else {
            objectField.takeOverScanOf(existing)
        }
        placeObjectField(objectField, existing, sortFields)
        return objectField
    }

    override val metaCollection: MetaCollection
        get() = generateSequence(this as MetaObject?) { it.parentObject }
            .filterIsInstance<MetaCollection>()
            .first()

    override val fieldCount: Int
        get() {
            var count = 0
            for (_field in fields) {
                count += _field.fieldCount
            }
            return count
        }

    companion object {
        const val TYPE_OBJECT: Int = 4999544
        const val TYPE_ARRAY: Int = 4999545

        val FIELDS_COMPARATOR: Comparator<MetaField> = Comparator { o1: MetaField, o2: MetaField ->
            if (o1 == o2) {
                return@Comparator 0
            } else if ("_id" == o1.name) {
                return@Comparator -1
            } else if ("_id" == o2.name) {
                return@Comparator 1
            }
            o1.name.compareTo(o2.name)
        }

        private const val DISCOVER_CHILD_CASCADE_DEEPNESS = 25
    }
}
