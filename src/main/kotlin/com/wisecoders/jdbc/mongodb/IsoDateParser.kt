package com.wisecoders.jdbc.mongodb

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Date

/**
 * Parses the argument of the shell's `ISODate("…")` as mongosh does: a date-time without an offset
 * is UTC, never the JVM's time zone, and a date alone is UTC midnight.
 */
object IsoDateParser {

    private val ISO_DATE: Regex = Regex(
        "^(\\d{4})-?(\\d{2})-?(\\d{2})" +
            "(?:[T ](\\d{2})(?::?(\\d{2})(?::?(\\d{2})(?:\\.(\\d+))?)?)?" +
            "(Z|[+-]\\d{2}(?::?\\d{2})?)?)?$"
    )

    @JvmStatic
    fun parse(
        text: String,
    ): Date {
        val match: MatchResult = ISO_DATE.matchEntire(text)
            ?: throw IllegalArgumentException("\"$text\" is not a valid ISODate")
        val groups: List<String> = match.groupValues
        try {
            val dateTime: LocalDateTime = LocalDateTime.of(
                groups[1].toInt(),
                groups[2].toInt(),
                groups[3].toInt(),
                groups[4].toIntOrZero(),
                groups[5].toIntOrZero(),
                groups[6].toIntOrZero(),
                groups[7].fractionToNanos(),
            )
            return Date.from(dateTime.toInstant(groups[8].toOffset()))
        } catch (e: DateTimeException) {
            throw IllegalArgumentException("\"$text\" is not a valid ISODate: ${e.message}", e)
        }
    }

    private fun String.toIntOrZero(): Int = if (isEmpty()) {
        0
    } else {
        toInt()
    }

    private fun String.fractionToNanos(): Int = padEnd(9, '0').take(9).toInt()

    private fun String.toOffset(): ZoneOffset = if (isEmpty()) {
        ZoneOffset.UTC
    } else {
        ZoneOffset.of(this)
    }
}
