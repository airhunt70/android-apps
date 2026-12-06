package com.kimi.englishlessonapp.json

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTest {
    @Test
    fun parsesNestedObjectsAndArrays() {
        val value = Json.parse("""{"a":1,"b":[true,false,null,"x"],"c":{"d":2.5}}""")
        val obj = value as JsonValue.Obj
        assertEquals(1, (obj["a"] as JsonValue.Num).toIntExact())
        val array = (obj["b"] as JsonValue.Arr).items
        assertEquals(4, array.size)
        assertTrue((array[0] as JsonValue.Bool).value)
        assertEquals(JsonValue.Null, array[2])
        assertEquals("x", (array[3] as JsonValue.Str).value)
        assertEquals(2.5, (obj["c"] as JsonValue.Obj)["d"]?.let { (it as JsonValue.Num).value })
    }

    @Test
    fun parsesEscapesAndUnicode() {
        val value = Json.parse("""{"s":"a\"b\\c\nd\u0142"}""") as JsonValue.Obj
        assertEquals("a\"b\\c\ndł", (value["s"] as JsonValue.Str).value)
    }

    @Test
    fun preservesPolishDiacritics() {
        val value = Json.parse("""{"s":"Łódź, ćma, żaba"}""") as JsonValue.Obj
        assertEquals("Łódź, ćma, żaba", (value["s"] as JsonValue.Str).value)
    }

    @Test(expected = JsonParseException::class)
    fun rejectsTrailingContent() {
        Json.parse("""{"a":1} garbage""")
    }

    @Test(expected = JsonParseException::class)
    fun rejectsDuplicateKeys() {
        Json.parse("""{"a":1,"a":2}""")
    }

    @Test(expected = JsonParseException::class)
    fun rejectsMalformed() {
        Json.parse("""{"a":}""")
    }
}
