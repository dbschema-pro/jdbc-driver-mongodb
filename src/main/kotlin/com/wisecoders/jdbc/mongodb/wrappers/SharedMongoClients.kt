package com.wisecoders.jdbc.mongodb.wrappers

import com.mongodb.ConnectionString
import com.mongodb.client.MongoClient
import com.mongodb.client.MongoClients
import org.bson.UuidRepresentation

/**
 * One [MongoClient] per connection string, shared by every JDBC connection that names it, and closed when the last
 * of them releases it. A MongoClient holds the connection pool and the server monitors, so building one costs a full
 * connect (DNS, TLS, authentication), which a JDBC connection opened per action would otherwise pay each time.
 *
 * The key is the connection string with the credentials already in it, so connections of different users never share
 * a client.
 */
internal object SharedMongoClients {

    private class Entry(
        val client: MongoClient,
        var users: Int,
    )

    private val entries: MutableMap<String, Entry> = HashMap()

    @Synchronized
    fun acquire(
        connectionString: String,
    ): MongoClient {
        val entry: Entry = entries.getOrPut(connectionString) {
            Entry(client = MongoClients.create(DriverConnectionString(connectionString)), users = 0)
        }
        entry.users++
        return entry.client
    }

    @Synchronized
    fun release(
        connectionString: String,
    ) {
        val entry: Entry = entries[connectionString] ?: return
        entry.users--
        if (entry.users == 0) {
            entries.remove(connectionString)
            entry.client.close()
        }
    }

    private class DriverConnectionString(
        connectionString: String,
    ) : ConnectionString(connectionString) {
        override fun getMaxConnectionIdleTime(): Int {
            return Int.MAX_VALUE
        }

        override fun getUuidRepresentation(): UuidRepresentation {
            return UuidRepresentation.STANDARD
        }
    }
}
