package com.wisecoders.jdbc.mongodb

import java.io.InputStream
import java.time.Instant
import java.util.Date
import java.util.TimeZone
import org.assertj.core.api.WithAssertions
import org.bson.types.Decimal128
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.PolyglotException
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/**
 * Evaluates the query editor's shell script in a JVM whose default time zone is not UTC, then hands
 * each value to a Java method taking a `Map`, as the query editor's statements do. A shim that reads
 * dates in the JVM's zone stores them shifted by its offset, which a UTC machine would hide.
 */
@ResourceLock(Resources.TIME_ZONE)
class ShellDatesAndDecimalsTest : WithAssertions {

    private lateinit var previousTimeZone: TimeZone
    private lateinit var context: Context

    @BeforeEach
    fun setUp() {
        previousTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        context = Context.newBuilder("js").allowAllAccess(true).build()
        val initScript: String = MongoPreparedStatement::class.java.getResourceAsStream("init.js")!!
            .use { stream: InputStream -> stream.readBytes().decodeToString() }
        context.eval("js", initScript)
    }

    @AfterEach
    fun tearDown() {
        context.close()
        TimeZone.setDefault(previousTimeZone)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            """ISODate("2026-02-01T08:00:00Z")      | 2026-02-01T08:00:00Z""",
            """ISODate("2024-03-15T10:30:45.123Z")  | 2024-03-15T10:30:45.123Z""",
            """ISODate("2026-02-01T08:00:00+02:00") | 2026-02-01T06:00:00Z""",
            """ISODate("2026-02-01T08:00:00-0130")  | 2026-02-01T09:30:00Z""",
            """ISODate("2026-02-01T08:00:00")       | 2026-02-01T08:00:00Z""",
            """ISODate("2026-02-01 08:00")          | 2026-02-01T08:00:00Z""",
            """ISODate("2026-02-01")                | 2026-02-01T00:00:00Z""",
            """new Date("2026-01-01T10:20:30Z")     | 2026-01-01T10:20:30Z""",
            """new Date("2026-01-06")               | 2026-01-06T00:00:00Z""",
            """new Date(1767225600000)              | 2026-01-01T00:00:00Z""",
            """new Date(Date.UTC(2026, 0, 1))       | 2026-01-01T00:00:00Z""",
        ],
    )
    fun `a date stores the instant that was written`(
        expression: String,
        expectedInstant: String,
    ) {
        val result: Map<String, Any?> = convertJs("{d: $expression}")

        assertThat(result["d"]).isEqualTo(Date.from(Instant.parse(expectedInstant)))
    }

    @ParameterizedTest
    @ValueSource(strings = ["new Date()", "ISODate()"])
    fun `a date without arguments is the current instant`(
        expression: String,
    ) {
        val result: Map<String, Any?> = convertJs("{d: $expression}")

        assertThat(result["d"]).isInstanceOf(Date::class.java)
        assertThat(result["d"] as Date).isCloseTo(Date(), 5_000)
    }

    @Test
    fun `a date inside an array stores the instant that was written`() {
        val result: Map<String, Any?> = convertJs("{dates: [new Date(0)]}")

        assertThat(result["dates"]).isEqualTo(listOf(Date(0)))
    }

    @Test
    fun `an ISODate that is not an ISO date fails and names the input`() {
        assertThatThrownBy { convertJs("""{d: ISODate("not a date")}""") }
            .isInstanceOf(PolyglotException::class.java)
            .hasMessageContaining("not a date")
    }

    @Test
    fun `an invalid Date fails instead of being stored as an empty document`() {
        assertThatThrownBy { convertJs("""{d: new Date("not a date")}""") }
            .isInstanceOf(PolyglotException::class.java)
            .hasMessageContaining("Invalid Date")
    }

    @ParameterizedTest
    @ValueSource(strings = ["0.1", "19.99", "1234567890123456789.012345678901234"])
    fun `NumberDecimal stores a Decimal128 with every digit that was written`(
        digits: String,
    ) {
        val result: Map<String, Any?> = convertJs("""{n: NumberDecimal("$digits")}""")

        assertThat(result["n"]).isEqualTo(Decimal128.parse(digits))
    }

    private fun convertJs(
        jsObject: String,
    ): Map<String, Any?> {
        val receiver = MapReceiver()
        context.getBindings("js").putMember("receiver", receiver)
        context.eval("js", "receiver.receive($jsObject)")
        return receiver.converted
    }

    class MapReceiver {
        lateinit var converted: Map<String, Any?>

        fun receive(
            document: Map<*, *>,
        ) {
            converted = GraalConvertor.convertMap(document)
        }
    }
}
