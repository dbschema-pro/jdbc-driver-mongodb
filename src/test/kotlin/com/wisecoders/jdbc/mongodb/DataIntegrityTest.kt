package com.wisecoders.jdbc.mongodb

import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Statement
import org.assertj.core.api.WithAssertions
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
        for (collection in listOf("fix_null", "fix_upd", "fix_one", "fix_fau", "fix_rep", "fix_pipe", "fix_books", "fix_ids")) {
            execute("local.$collection.drop()")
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
    fun `a short hex id string is inserted as a string`() {
        execute("local.fix_ids.insertOne({_id:'beef', name:'short'})")

        assertThat(countRows("local.fix_ids.find({_id:'beef'})")).isEqualTo(1)
    }

    private fun execute(query: String) {
        val statement: Statement = con.createStatement()
        try {
            statement.executeQuery(query)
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
