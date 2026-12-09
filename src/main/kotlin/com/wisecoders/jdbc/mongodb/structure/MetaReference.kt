package com.wisecoders.jdbc.mongodb.structure


/**
 * Licensed under [CC BY-ND 4.0 DEED](https://creativecommons.org/licenses/by-nd/4.0/deed.en), copyright [Wise Coders GmbH](https://wisecoders.com), used by [DbSchema Database Designer](https://dbschema.com).
 * Code modifications allowed only as pull requests to the [public GIT repository](https://github.com/wise-coders/mongodb-jdbc-driver).
 */
class MetaReference(
    val fromField: MetaField,
    val pkCollection: MetaCollection
) {
    /**
     * Names the field and the collection that it points to, since one field may point to several collections and a
     * field points to each collection once. Two references of one collection meet in a name only where underscores
     * in the names line up, as field `a_b` to collection `c` and field `a` to collection `b_c` do.
     */
    val name: String
        get() = "ref_" + fromField.nameWithPath + "_" + pkCollection.name
}
