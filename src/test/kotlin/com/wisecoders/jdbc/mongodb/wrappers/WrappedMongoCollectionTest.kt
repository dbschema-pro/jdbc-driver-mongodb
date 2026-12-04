package com.wisecoders.jdbc.mongodb.wrappers

import com.mongodb.client.ClientSession
import java.lang.reflect.Method
import org.assertj.core.api.WithAssertions
import org.junit.jupiter.api.Test

class WrappedMongoCollectionTest : WithAssertions {

    // A statement has no way to start a session, so an overload taking one could only be bound by
    // GraalJS accepting a plain JS object as a ClientSession and passing it on to the server.
    @Test
    fun `no public method takes a ClientSession`() {
        val methodsTakingASession: List<String> = WrappedMongoCollection::class.java.methods
            .filter { method: Method -> method.parameterTypes.contains(ClientSession::class.java) }
            .map { method: Method -> method.toString() }

        assertThat(methodsTakingASession).isEmpty()
    }
}
