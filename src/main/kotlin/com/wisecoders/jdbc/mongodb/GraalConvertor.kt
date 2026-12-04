package com.wisecoders.jdbc.mongodb

import com.fasterxml.jackson.databind.ObjectMapper
import com.mongodb.BasicDBObject
import java.util.Date
import org.bson.BsonRegularExpression
import org.bson.conversions.Bson
import org.graalvm.polyglot.Value

/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en),
 * copyright [Wise Coders GmbH](https://wisecoders.com),
 * used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the
 * [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
object GraalConvertor {

    private const val MONGODB_REGULAR_EXPRESSION_FLAGS: String = "imsux"

    private val mapper: ObjectMapper = ObjectMapper()

    /**
     * Converts an object into a BSON representation.
     */
    fun toBson(obj: Any?): Bson = when (obj) {
        null -> BasicDBObject()
        is Map<*, *> -> {
            require(obj.toRegularExpressionOrNull() == null) {
                "a regular expression cannot stand where a document is expected, such as a whole filter: write {field: /…/}"
            }
            BasicDBObject(convertMap(obj))
        }
        is List<*> -> BasicDBObject("array", toList(obj) as Any) // pack list
        else -> BasicDBObject.parse(mapper.writeValueAsString(obj))
    }

    /**
     * Converts a source into a list of BSON objects if possible.
     */
    fun toList(source: Any?): MutableList<Bson?> {
        return when (source) {
            is Map<*, *> -> if (mapIsArray(source)) {
                val array = mutableListOf<Bson?>()
                for (i in 0 until source.size) {
                    array.add(toBson(source["$i"]))
                }
                array
            } else ArrayList()

            is List<*> -> {
                val ret = mutableListOf<Bson?>()
                for (obj in source) {
                    ret.add(toBson(obj))
                }
                ret
            }

            else -> ArrayList()
        }
    }

    /**
     * Recursively converts a map and the maps and lists inside it. Null values are kept: dropping
     * them would turn a filter like `{field: null}` into a match-everything filter. A string `_id`
     * stays a string, as in mongosh, even where it looks like an ObjectId; `ObjectId("…")` makes an
     * ObjectId.
     */
    fun convertMap(
        map: Map<*, *>,
    ): Map<String, Any?> {
        val result: MutableMap<String, Any?> = mutableMapOf()
        for ((key, value) in map) {
            result[key!! as String] = convertValue(value)
        }
        return result
    }

    /**
     * A nested JS array reaches Java as a `List` and a nested JS object as a `Map`, so a nested
     * `Map` is always an object, even where its keys look like array indexes. A JS `Date` also
     * reaches Java as a `Map`, so it is picked out first, or it would be stored as an empty document.
     */
    private fun convertValue(
        value: Any?,
    ): Any? {
        return when (value) {
            is Map<*, *> -> value.toRegularExpressionOrNull() ?: value.jsDateOrNull() ?: convertMap(value)
            is List<*> -> value.map { element: Any? -> convertValue(element) }
            else -> value
        }
    }

    private fun Map<*, *>.jsDateOrNull(): Date? {
        val guestValue: Value = Value.asValue(this)
        if (guestValue.isHostObject) {
            return null
        }
        if (guestValue.isInstant) {
            return Date.from(guestValue.asInstant())
        }
        require(guestValue.metaObject?.metaQualifiedName != "Date") {
            "an Invalid Date, from a JavaScript Date of an unparsable value, cannot be stored as a BSON date"
        }
        return null
    }

    /**
     * A JS `RegExp` reaches Java as a `Map` without entries, because it has no enumerable
     * properties; its pattern is reachable only through the polyglot value. A map that DbSchema
     * builds itself is a host object, so it is never taken for a regular expression.
     */
    private fun Map<*, *>.toRegularExpressionOrNull(): BsonRegularExpression? {
        if (isNotEmpty()) {
            return null
        }
        val polyglotValue: Value = Value.asValue(this)
        if (polyglotValue.isHostObject || polyglotValue.metaObject?.metaSimpleName != "RegExp") {
            return null
        }
        // MongoDB rejects the JS-only flags, such as g and y
        val options: String = polyglotValue.getMember("flags").asString()
            .filter { flag: Char -> flag in MONGODB_REGULAR_EXPRESSION_FLAGS }
        return BsonRegularExpression(polyglotValue.getMember("source").asString(), options)
    }

    /**
     * Checks if a map represents an array-like structure (indexed by stringified integers). A JS
     * array takes that shape only where it is itself passed to a parameter declared as `Map`.
     */
    private fun mapIsArray(map: Map<*, *>): Boolean =
        map.isNotEmpty() && map.containsKey("0")
}
