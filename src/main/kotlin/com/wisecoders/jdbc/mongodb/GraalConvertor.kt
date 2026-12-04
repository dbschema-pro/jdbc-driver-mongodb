package com.wisecoders.jdbc.mongodb

import com.fasterxml.jackson.databind.ObjectMapper
import com.mongodb.BasicDBObject
import org.bson.conversions.Bson
import org.bson.types.ObjectId

/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en),
 * copyright [Wise Coders GmbH](https://wisecoders.com),
 * used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the
 * [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
object GraalConvertor {

    private val mapper: ObjectMapper = ObjectMapper()

    /**
     * Converts an object into a BSON representation.
     */
    fun toBson(obj: Any?): Bson = when (obj) {
        null -> BasicDBObject()
        is Map<*, *> -> BasicDBObject(convertMap(obj))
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
     * Recursively converts a map, handling arrays and ObjectIds. Null values are kept:
     * dropping them would turn a filter like `{field: null}` into a match-everything filter.
     */
    fun convertMap(map: Map<*, *>): Map<String, Any?> {
        val result: MutableMap<String, Any?> = mutableMapOf()
        for ((key, value) in map) {
            when {
                value is Map<*, *> -> result[key!! as String] = convertMapValue(value)
                key == "_id" && value is String && ObjectId.isValid(value) -> result["_id"] = ObjectId(value)
                else -> result[key!! as String] = value
            }
        }
        return result
    }

    private fun convertMapValue(value: Map<*, *>): Any {
        return if (mapIsArray(value)) {
            mapToArray(value)
        } else {
            convertMap(value)
        }
    }

    /**
     * Checks if a map represents an array-like structure (indexed by stringified integers).
     */
    private fun mapIsArray(map: Map<*, *>): Boolean =
        map.isNotEmpty() && map.containsKey("0")

    /**
     * Converts a map with numeric string keys into a list.
     */
    private fun mapToArray(map: Map<*, *>): List<Any?> {
        val array: MutableList<Any?> = mutableListOf()
        var i = 0
        while (map.containsKey("$i")) {
            val obj = map["$i"]
            array += if (obj is Map<*, *>) {
                convertMapValue(obj)
            } else {
                obj
            }
            i++
        }
        return array
    }
}
