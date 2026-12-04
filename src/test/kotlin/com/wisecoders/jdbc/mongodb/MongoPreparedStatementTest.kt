package com.wisecoders.jdbc.mongodb

import com.wisecoders.jdbc.mongodb.MongoPreparedStatement.CollectionReference
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class MongoPreparedStatementTest : WithAssertions {

    @Nested
    inner class ParseCollectionReference {

        @Test
        fun `database dot collection`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("mydb.orders"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `collection name may contain dots`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("mydb.system.profile"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "system.profile"))
        }

        @Test
        fun `getDatabase and getCollection calls`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("client.getDatabase('mydb').getCollection('orders')"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `getDatabase and getCollection calls with trailing text`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("client.getDatabase('mydb').getCollection('orders').x"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `getDatabase call with a plain collection name`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("client.getDatabase('mydb').orders"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "orders"))
        }

        @Test
        fun `getCollection call reached over the database name`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("mydb.getCollection('my.orders')"))
                .isEqualTo(CollectionReference(databaseName = "mydb", collectionName = "my.orders"))
        }

        @Test
        fun `a reference without a database is not parsed`() {
            assertThat(MongoPreparedStatement.parseCollectionReference("orders")).isNull()
        }
    }
}
