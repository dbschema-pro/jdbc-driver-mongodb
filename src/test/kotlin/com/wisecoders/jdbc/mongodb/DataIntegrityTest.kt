package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import org.assertj.core.api.WithAssertions
import org.bson.BsonRegularExpression
import org.bson.Document
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

/**
 * Runs against a local MongoDB (e.g. `docker run -d -p 27017:27017 mongo:7`). Uses the `local`
 * database like the other integration tests, with `fix_` prefixed collections dropped per test.
 */
@Disabled("disabled until we figure out how to run tests needing docker containers")
class DataIntegrityTest : WithAssertions {

    private lateinit var con: Connection

    @BeforeEach
    fun setUp() {
        Class.forName("com.wisecoders.jdbc.mongodb.JdbcDriver")
        con = DriverManager.getConnection(URL, null, null)
        for (collection in listOf("fix_null", "fix_obj", "fix_upd", "fix_one", "fix_fau", "fix_rep", "fix_pipe", "fix_books", "fix_ids", "fix_save", "fix_idx", "fix_import", "fix_regex", "fix.dotted.name")) {
            execute("local.getCollection('$collection').drop()")
        }
    }

    @AfterEach
    fun tearDown() {
        con.close()
    }

    @Test
    fun `deleteMany with a null filter value deletes only the matching documents`() {
        execute("local.fix_null.insertOne({name:'a', deletedAt:null})")
        execute("local.fix_null.insertOne({name:'b', deletedAt:'kept'})")
        execute("local.fix_null.insertOne({name:'c'})")

        execute("local.fix_null.deleteMany({deletedAt:null})")

        assertThat(countRows("local.fix_null.find()")).isEqualTo(1)
        assertThat(countRows("local.fix_null.find({name:'b'})")).isEqualTo(1)
    }

    @Test
    fun `an inserted array keeps null elements`() {
        execute("local.fix_null.insertOne({tags:[1,null,3]})")

        assertThat(countRows("local.fix_null.find({tags:{\$size:3}})")).isEqualTo(1)
    }

    @Test
    fun `an inserted object with a key named 0 keeps its other keys`() {
        execute("local.fix_obj.insertOne({doc:{'0':'a', name:'x'}})")

        assertThat(countRows("local.fix_obj.find({'doc.name':'x'})")).isEqualTo(1)
    }

    @Test
    fun `a regular expression literal in a filter matches like in mongosh`() {
        execute("local.fix_regex.insertOne({s:'ABBC'})")

        assertThat(countRows("local.fix_regex.find({s:/ab+c/i})")).isEqualTo(1)
        assertThat(countRows("local.fix_regex.find({s:{\$in:[/^x/, /BB/]}})")).isEqualTo(1)
    }

    @Test
    fun `an inserted regular expression literal keeps its pattern and options`() {
        execute("local.fix_regex.insertOne({_id:1, r:/ab+c/gi})")

        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery("local.fix_regex.find({_id:1})")
            resultSet.next()
            val document: Document = resultSet.getObject(1) as Document
            assertThat(document["r"]).isEqualTo(BsonRegularExpression("ab+c", "i"))
        } finally {
            statement.close()
        }
    }

    @Test
    fun `a regular expression as the whole filter fails instead of matching everything`() {
        execute("local.fix_regex.insertOne({s:'abc'})")

        assertThatThrownBy { countRows("local.fix_regex.find(/^a/)") }
            .isInstanceOf(SQLException::class.java)
            .hasMessageContaining("regular expression")
    }

    @Test
    fun `update modifies a single document like the mongo shell`() {
        execute("local.fix_upd.insertOne({grp:1, name:'a'})")
        execute("local.fix_upd.insertOne({grp:1, name:'b'})")
        execute("local.fix_upd.insertOne({grp:1, name:'c'})")

        execute("local.fix_upd.update({grp:1},{\$set:{done:true}})")

        assertThat(countRows("local.fix_upd.find({done:true})")).isEqualTo(1)
    }

    @Test
    fun `update with multi true modifies all matching documents`() {
        execute("local.fix_upd.insertOne({grp:1, name:'a'})")
        execute("local.fix_upd.insertOne({grp:1, name:'b'})")

        execute("local.fix_upd.update({grp:1},{\$set:{done:true}},{multi:true})")

        assertThat(countRows("local.fix_upd.find({done:true})")).isEqualTo(2)
    }

    @Test
    fun `updateOne still updates a single document`() {
        execute("local.fix_one.insertOne({t:1})")
        execute("local.fix_one.insertOne({t:1})")

        execute("local.fix_one.updateOne({t:1},{\$set:{u:1}})")

        assertThat(countRows("local.fix_one.find({u:1})")).isEqualTo(1)
    }

    @Test
    fun `updateOne with upsert inserts when nothing matches`() {
        execute("local.fix_one.updateOne({_id:2},{\$set:{name:'u1'}},{upsert:true})")

        assertThat(countRows("local.fix_one.find({_id:2, name:'u1'})")).isEqualTo(1)
    }

    @Test
    fun `updateMany with upsert inserts when nothing matches`() {
        execute("local.fix_upd.updateMany({_id:2},{\$set:{name:'u2'}},{upsert:true})")

        assertThat(countRows("local.fix_upd.find({_id:2, name:'u2'})")).isEqualTo(1)
    }

    @Test
    fun `updateMany with options updates every matching document`() {
        execute("local.fix_upd.insertOne({grp:1})")
        execute("local.fix_upd.insertOne({grp:1})")

        execute("local.fix_upd.updateMany({grp:1},{\$set:{w:1}},{upsert:false})")

        assertThat(countRows("local.fix_upd.find({w:1})")).isEqualTo(2)
    }

    @Test
    fun `updateOne accepts an aggregation pipeline update`() {
        execute("local.fix_pipe.insertOne({name:'q'})")

        execute("local.fix_pipe.updateOne({name:'q'}, [{\$set:{stage:'done'}}])")

        assertThat(countRows("local.fix_pipe.find({stage:'done'})")).isEqualTo(1)
    }

    @Test
    fun `findOneAndUpdate updates the document`() {
        execute("local.fix_fau.insertOne({name:'Java', qty:2})")

        execute("local.fix_fau.findOneAndUpdate({name:'Java'},{\$set:{qty:99}})")

        assertThat(countRows("local.fix_fau.find({qty:99})")).isEqualTo(1)
    }

    @Test
    fun `findOneAndUpdate accepts options`() {
        execute("local.fix_fau.insertOne({name:'Java', qty:2})")

        execute("local.fix_fau.findOneAndUpdate({name:'Missing'},{\$set:{qty:1}},{upsert:true})")

        assertThat(countRows("local.fix_fau.find({name:'Missing'})")).isEqualTo(1)
    }

    @Test
    fun `findOneAndUpdate with returnNewDocument returns the updated document`() {
        execute("local.fix_fau.insertOne({_id:1, qty:2})")

        val returned: Any? = firstObject("local.fix_fau.findOneAndUpdate({_id:1},{\$set:{qty:99}},{returnNewDocument:true})")

        assertThat(returned).isInstanceOf(Document::class.java)
        assertThat((returned as Document)["qty"]).isEqualTo(99)
        assertThat(countRows("local.fix_fau.find({_id:1, qty:99})")).isEqualTo(1)
    }

    @Test
    fun `findOneAndUpdate with returnDocument after returns the updated document`() {
        execute("local.fix_fau.insertOne({_id:1, qty:2})")

        val returned: Any? = firstObject("local.fix_fau.findOneAndUpdate({_id:1},{\$set:{qty:99}},{returnDocument:'after'})")

        assertThat(returned).isInstanceOf(Document::class.java)
        assertThat((returned as Document)["qty"]).isEqualTo(99)
    }

    @Test
    fun `findOneAndReplace with returnDocument after returns the replacement`() {
        execute("local.fix_rep.insertOne({_id:1, a:1})")

        val returned: Any? = firstObject("local.fix_rep.findOneAndReplace({_id:1},{b:2},{returnDocument:'after'})")

        assertThat(returned).isInstanceOf(Document::class.java)
        assertThat((returned as Document)["b"]).isEqualTo(2)
    }

    @Test
    fun `findOneAndUpdate accepts an aggregation pipeline update`() {
        execute("local.fix_fau.insertOne({name:'p'})")

        execute("local.fix_fau.findOneAndUpdate({name:'p'}, [{\$set:{stage:'done'}}])")

        assertThat(countRows("local.fix_fau.find({stage:'done'})")).isEqualTo(1)
    }

    @Test
    fun `findOneAndReplace replaces the document`() {
        execute("local.fix_rep.insertOne({name:'x', a:1})")

        execute("local.fix_rep.findOneAndReplace({name:'x'},{name:'x', b:2})")

        assertThat(countRows("local.fix_rep.find({b:2})")).isEqualTo(1)
        assertThat(countRows("local.fix_rep.find({a:1})")).isEqualTo(0)
    }

    @Test
    fun `executeUpdate writes to the referenced collection`() {
        val preparedStatement: PreparedStatement =
            con.prepareStatement("UPDATE client.getDatabase('local').getCollection('fix_books')")
        preparedStatement.setObject(1, Document("_id", "book-1").append("name", "Kotlin"))
        preparedStatement.executeUpdate()
        preparedStatement.close()

        assertThat(countRows("local.fix_books.find({name:'Kotlin'})")).isEqualTo(1)
    }

    @Test
    fun `replaceOne with upsert inserts when nothing matches`() {
        execute("local.fix_rep.replaceOne({name:'missing'},{name:'missing', b:1},{upsert:true})")

        assertThat(countRows("local.fix_rep.find({name:'missing', b:1})")).isEqualTo(1)
    }

    @Test
    fun `createIndexes accepts plain key documents`() {
        execute("local.fix_idx.insertOne({name:'a'})")

        execute("local.fix_idx.createIndexes([{name:1}])")

        assertThat(countRows("local.fix_idx.listIndexes()")).isEqualTo(2)
    }

    @Test
    fun `executeUpdate saves an edited document that has an _id`() {
        execute("local.fix_save.insertOne({_id:1, name:'original'})")

        val updated: Int = executeUpdate("UPDATE client.getDatabase('local').fix_save", Document("_id", 1).append("name", "edited"))

        assertThat(updated).isEqualTo(1)
        assertThat(countRows("local.fix_save.find({_id:1, name:'edited'})")).isEqualTo(1)
    }

    @Test
    fun `executeUpdate saves a document whose _id is a 24 character hex string`() {
        execute("local.fix_save.insertOne({_id:'0123456789abcdef01234567', name:'original'})")

        executeUpdate(
            "UPDATE client.getDatabase('local').fix_save",
            Document("_id", "0123456789abcdef01234567").append("name", "edited"),
        )

        assertThat(countRows("local.fix_save.find({_id:'0123456789abcdef01234567', name:'edited'})")).isEqualTo(1)
    }

    @Test
    fun `executeUpdate reports no row when the document to delete is missing`() {
        execute("local.fix_save.insertOne({_id:1, name:'kept'})")

        val deleted: Int = executeUpdate("DELETE FROM client.getDatabase('local').fix_save", Document("_id", 404))

        assertThat(deleted).isEqualTo(0)
        assertThat(countRows("local.fix_save.find()")).isEqualTo(1)
    }

    @Test
    fun `executeUpdate reports the deleted row`() {
        execute("local.fix_save.insertOne({_id:1, name:'deleted'})")

        val deleted: Int = executeUpdate("DELETE FROM client.getDatabase('local').fix_save", Document("_id", 1))

        assertThat(deleted).isEqualTo(1)
        assertThat(countRows("local.fix_save.find()")).isEqualTo(0)
    }

    @Test
    fun `executeUpdate stores a document in a collection whose name contains dots`() {
        executeUpdate("UPDATE local.fix.dotted.name", Document("name", "generated"))

        assertThat(countRows("local.getCollection('fix.dotted.name').find({name:'generated'})")).isEqualTo(1)
    }

    @Test
    fun `executeUpdate deletes a document from a collection whose name contains dots`() {
        execute("local.getCollection('fix.dotted.name').insertOne({_id:1, name:'deleted'})")

        val deleted: Int = executeUpdate("DELETE FROM local.fix.dotted.name", Document("_id", 1))

        assertThat(deleted).isEqualTo(1)
        assertThat(countRows("local.getCollection('fix.dotted.name').find()")).isEqualTo(0)
    }

    @Test
    fun `a dotted collection name typed as members fails with the getCollection hint`() {
        assertThatThrownBy { execute("local.fix.dotted.name.find()") }
            .isInstanceOf(SQLException::class.java)
            .hasMessageContaining("Cannot read property 'name' of undefined")
            .hasMessageContaining(MongoPreparedStatement.DOTTED_COLLECTION_HINT)
    }

    @Test
    fun `a short hex id string is inserted as a string`() {
        execute("local.fix_ids.insertOne({_id:'beef', name:'short'})")

        assertThat(countRows("local.fix_ids.find({_id:'beef'})")).isEqualTo(1)
    }

    @Test
    fun `a 24 character hex id string is found by the string`() {
        execute("local.fix_ids.insertOne({_id:'0123456789abcdef01234567', name:'hex'})")

        assertThat(countRows("local.fix_ids.find({_id:'0123456789abcdef01234567'})")).isEqualTo(1)
    }

    @Test
    fun `executeUpdate stores Extended JSON wrappers of a loaded file as BSON types`() {
        executeUpdate(
            "UPDATE client.getDatabase('local').fix_import",
            mapOf(
                "name" to "Ann",
                "id_ref" to mapOf("\$oid" to "507f1f77bcf86cd799439011"),
                "when" to mapOf("\$date" to "2024-03-15T10:30:45.123Z"),
                "dec" to mapOf("\$numberDecimal" to "19.99"),
            ),
        )

        assertThat(
            countRows(
                "local.fix_import.find({name:'Ann', id_ref:{\$type:'objectId'}, when:{\$type:'date'}, dec:{\$type:'decimal'}})",
            ),
        ).isEqualTo(1)
    }

    @Test
    fun `executeUpdate stores an Extended JSON _id of a loaded file as an ObjectId`() {
        executeUpdate(
            "UPDATE client.getDatabase('local').fix_import",
            mapOf("_id" to mapOf("\$oid" to "507f1f77bcf86cd799439011"), "name" to "Ann"),
        )

        assertThat(countRows("local.fix_import.find({_id:{\$type:'objectId'}, name:'Ann'})")).isEqualTo(1)
    }

    private fun executeUpdate(
        sql: String,
        document: Map<String, *>,
    ): Int {
        val preparedStatement: PreparedStatement = con.prepareStatement(sql)
        try {
            preparedStatement.setObject(1, document)
            return preparedStatement.executeUpdate()
        } finally {
            preparedStatement.close()
        }
    }

    private fun execute(query: String) {
        val statement: Statement = con.createStatement()
        try {
            statement.executeQuery(query)
        } finally {
            statement.close()
        }
    }

    private fun firstObject(query: String): Any? {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery(query)
            assertThat(resultSet.next()).`as`("a row from: $query").isTrue()
            return resultSet.getObject(1)
        } finally {
            statement.close()
        }
    }

    private fun countRows(query: String): Int {
        val statement: Statement = con.createStatement()
        try {
            val resultSet: ResultSet = statement.executeQuery(query)
            var rows = 0
            while (resultSet.next()) {
                rows++
            }
            return rows
        } finally {
            statement.close()
        }
    }

    companion object {
        private const val URL =
            "mongodb://localhost:27017/local?connectTimeoutMS=2000&serverSelectionTimeoutMS=2000"
    }
}
