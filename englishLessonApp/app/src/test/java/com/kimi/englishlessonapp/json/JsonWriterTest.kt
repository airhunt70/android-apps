package com.kimi.englishlessonapp.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonWriterTest {

    @Test
    fun roundTripsNestedStructures() {
        val value = JsonWriter.obj(
            linkedMapOf(
                "a" to JsonWriter.num(1),
                "b" to JsonWriter.str("two"),
                "c" to JsonWriter.bool(true),
                "d" to JsonValue.Null,
                "e" to JsonWriter.arr(listOf(JsonWriter.num(1.5), JsonWriter.str("x"))),
                "f" to JsonWriter.obj(linkedMapOf("g" to JsonWriter.num(-7L))),
            ),
        )

        assertEquals(value, Json.parse(JsonWriter.write(value)))
    }

    @Test
    fun escapesQuotesBackslashesAndControlCharacters() {
        val text = "a\"b\\c\nd\te\rf\u0001"

        val encoded = JsonWriter.write(JsonWriter.str(text))

        assertEquals(text, (Json.parse(encoded) as JsonValue.Str).value)
    }

    @Test
    fun writesIntegralNumbersWithoutADecimalPoint() {
        assertEquals("1", JsonWriter.write(JsonWriter.num(1)))
        assertEquals("1700000000000", JsonWriter.write(JsonWriter.num(1_700_000_000_000L)))
        assertEquals("2.5", JsonWriter.write(JsonWriter.num(2.5)))
    }

    @Test
    fun rejectsNonFiniteNumbers() {
        assertThrows(JsonEncodeException::class.java) {
            JsonWriter.write(JsonWriter.num(Double.NaN))
        }
    }

    @Test
    fun serializesEmptyObjectAndArray() {
        assertEquals("{}", JsonWriter.write(JsonWriter.obj(emptyMap())))
        assertEquals("[]", JsonWriter.write(JsonWriter.arr(emptyList())))
    }
}
