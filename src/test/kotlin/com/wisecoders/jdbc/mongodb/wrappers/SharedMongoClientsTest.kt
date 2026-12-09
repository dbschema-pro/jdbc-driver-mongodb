package com.wisecoders.jdbc.mongodb.wrappers

import com.mongodb.client.MongoClient
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.Test

/**
 * A MongoClient connects lazily, in its background monitors, so the clients here are built on a port where no server
 * listens. Each test uses its own URL, so the tests share no entry of the registry.
 */
class SharedMongoClientsTest : WithAssertions {

    @Test
    fun `two acquisitions of one connection string answer the same client`() {
        val url = "mongodb://localhost:1/same?serverSelectionTimeoutMS=1"

        val first: MongoClient = SharedMongoClients.acquire(url)
        val second: MongoClient = SharedMongoClients.acquire(url)

        assertThat(second).isSameAs(first)
        releaseTwice(url)
    }

    @Test
    fun `different connection strings answer different clients`() {
        val firstUrl = "mongodb://user1:secret@localhost:1/different?serverSelectionTimeoutMS=1"
        val secondUrl = "mongodb://user2:secret@localhost:1/different?serverSelectionTimeoutMS=1"

        val first: MongoClient = SharedMongoClients.acquire(firstUrl)
        val second: MongoClient = SharedMongoClients.acquire(secondUrl)

        assertThat(second).isNotSameAs(first)
        SharedMongoClients.release(firstUrl)
        SharedMongoClients.release(secondUrl)
    }

    @Test
    fun `a client stays shared until its last user releases it`() {
        val url = "mongodb://localhost:1/kept?serverSelectionTimeoutMS=1"
        val first: MongoClient = SharedMongoClients.acquire(url)
        SharedMongoClients.acquire(url)

        SharedMongoClients.release(url)

        assertThat(SharedMongoClients.acquire(url)).isSameAs(first)
        releaseTwice(url)
    }

    @Test
    fun `after its last user releases it, the next acquisition answers a new client`() {
        val url = "mongodb://localhost:1/renewed?serverSelectionTimeoutMS=1"
        val first: MongoClient = SharedMongoClients.acquire(url)
        SharedMongoClients.acquire(url)
        releaseTwice(url)

        val next: MongoClient = SharedMongoClients.acquire(url)

        assertThat(next).isNotSameAs(first)
        SharedMongoClients.release(url)
    }

    private fun releaseTwice(url: String) {
        SharedMongoClients.release(url)
        SharedMongoClients.release(url)
    }
}
