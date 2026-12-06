package com.kimi.englishlessonapp.json

import kotlin.math.abs
import kotlin.math.floor

class JsonEncodeException(message: String) : Exception(message)

/**
 * Minimal, dependency-free serializer for [JsonValue], the writing counterpart to [Json.parse].
 *
 * It is deliberately paired with the hand-rolled parser instead of a JSON library so the backup
 * codec stays testable on a plain JVM. Output is compact (no insignificant whitespace), object key
 * order is preserved from the field map, and integral numbers are written without a trailing `.0`.
 */
object JsonWriter {
    fun write(value: JsonValue): String {
        val builder = StringBuilder()
        writeValue(builder, value)
        return builder.toString()
    }

    fun obj(fields: Map<String, JsonValue>): JsonValue.Obj = JsonValue.Obj(LinkedHashMap(fields))

    fun arr(items: List<JsonValue>): JsonValue.Arr = JsonValue.Arr(items)

    fun str(value: String): JsonValue = JsonValue.Str(value)

    fun strOrNull(value: String?): JsonValue =
        if (value == null) JsonValue.Null else JsonValue.Str(value)

    fun num(value: Double): JsonValue = JsonValue.Num(value)

    fun num(value: Long): JsonValue = JsonValue.Num(value.toDouble())

    fun num(value: Int): JsonValue = JsonValue.Num(value.toDouble())

    fun bool(value: Boolean): JsonValue = JsonValue.Bool(value)

    private fun writeValue(sb: StringBuilder, value: JsonValue) {
        when (value) {
            is JsonValue.Obj -> {
                sb.append('{')
                var first = true
                for ((key, field) in value.fields) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, key)
                    sb.append(':')
                    writeValue(sb, field)
                }
                sb.append('}')
            }

            is JsonValue.Arr -> {
                sb.append('[')
                value.items.forEachIndexed { index, item ->
                    if (index > 0) sb.append(',')
                    writeValue(sb, item)
                }
                sb.append(']')
            }

            is JsonValue.Str -> writeString(sb, value.value)
            is JsonValue.Num -> sb.append(number(value.value))
            is JsonValue.Bool -> sb.append(if (value.value) "true" else "false")
            JsonValue.Null -> sb.append("null")
        }
    }

    private fun number(value: Double): String {
        if (!value.isFinite()) throw JsonEncodeException("cannot encode a non-finite number")
        return if (value == floor(value) && abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            value.toString()
        }
    }

    private fun writeString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (char in value) {
            when (char) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else ->
                    if (char < ' ') {
                        sb.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(char)
                    }
            }
        }
        sb.append('"')
    }
}
