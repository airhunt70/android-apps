package com.kimi.englishlessonapp.json

/**
 * Minimal, dependency-free JSON tree used by the `.plpack` validator and the lesson reader.
 *
 * The project deliberately avoids a JSON library: packs are small, the schema is strict, and a
 * hand-rolled parser keeps the importer testable on a plain JVM (no Android `org.json`).
 */
sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue {
        operator fun get(key: String): JsonValue? = fields[key]
    }

    data class Arr(val items: List<JsonValue>) : JsonValue

    data class Str(val value: String) : JsonValue

    data class Num(val value: Double) : JsonValue {
        fun isIntegral(): Boolean = value.isFinite() && value == Math.floor(value)

        fun toIntExact(): Int? =
            if (isIntegral() && value >= Int.MIN_VALUE && value <= Int.MAX_VALUE) value.toInt() else null
    }

    data class Bool(val value: Boolean) : JsonValue

    data object Null : JsonValue
}

class JsonParseException(message: String) : Exception(message)

object Json {
    fun parse(text: String): JsonValue {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.atEnd()) {
            throw JsonParseException("Unexpected trailing content at offset ${parser.position}")
        }
        return value
    }

    private class Parser(private val text: String) {
        var position: Int = 0
            private set

        fun atEnd(): Boolean = position >= text.length

        fun skipWhitespace() {
            while (position < text.length && text[position].let { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) {
                position++
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            if (atEnd()) throw JsonParseException("Unexpected end of input")
            return when (val c = text[position]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> if (c == '-' || c in '0'..'9') parseNumber() else
                    throw JsonParseException("Unexpected character '$c' at offset $position")
            }
        }

        private fun parseObject(): JsonValue.Obj {
            expect('{')
            val fields = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (peek() == '}') {
                position++
                return JsonValue.Obj(fields)
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') throw JsonParseException("Expected object key at offset $position")
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                if (fields.put(key, value) != null) {
                    throw JsonParseException("Duplicate object key '$key'")
                }
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return JsonValue.Obj(fields)
                    }
                    else -> throw JsonParseException("Expected ',' or '}' at offset $position")
                }
            }
        }

        private fun parseArray(): JsonValue.Arr {
            expect('[')
            val items = ArrayList<JsonValue>()
            skipWhitespace()
            if (peek() == ']') {
                position++
                return JsonValue.Arr(items)
            }
            while (true) {
                items += parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return JsonValue.Arr(items)
                    }
                    else -> throw JsonParseException("Expected ',' or ']' at offset $position")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) throw JsonParseException("Unterminated string")
                when (val c = text[position++]) {
                    '"' -> return sb.toString()
                    '\\' -> sb.append(parseEscape())
                    else -> {
                        if (c.code < 0x20) throw JsonParseException("Unescaped control char in string")
                        sb.append(c)
                    }
                }
            }
        }

        private fun parseEscape(): Char {
            if (atEnd()) throw JsonParseException("Unterminated escape")
            return when (val c = text[position++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> parseUnicodeEscape()
                else -> throw JsonParseException("Invalid escape '\\$c' at offset ${position - 1}")
            }
        }

        private fun parseUnicodeEscape(): Char {
            if (position + 4 > text.length) throw JsonParseException("Truncated unicode escape")
            val hex = text.substring(position, position + 4)
            position += 4
            return hex.toIntOrNull(16)?.toChar()
                ?: throw JsonParseException("Invalid unicode escape \\u$hex")
        }

        private fun parseNumber(): JsonValue.Num {
            val start = position
            if (peek() == '-') position++
            if (atEnd() || peek() !in '0'..'9') throw JsonParseException("Invalid number at offset $start")
            while (!atEnd() && peek() in '0'..'9') position++
            if (peek() == '.') {
                position++
                if (atEnd() || peek() !in '0'..'9') throw JsonParseException("Invalid fraction at offset $start")
                while (!atEnd() && peek() in '0'..'9') position++
            }
            if (!atEnd() && (peek() == 'e' || peek() == 'E')) {
                position++
                if (!atEnd() && (peek() == '+' || peek() == '-')) position++
                if (atEnd() || peek() !in '0'..'9') throw JsonParseException("Invalid exponent at offset $start")
                while (!atEnd() && peek() in '0'..'9') position++
            }
            val literal = text.substring(start, position)
            val value = literal.toDoubleOrNull() ?: throw JsonParseException("Invalid number '$literal'")
            return JsonValue.Num(value)
        }

        private fun parseBoolean(): JsonValue.Bool {
            if (text.startsWith("true", position)) {
                position += 4
                return JsonValue.Bool(true)
            }
            if (text.startsWith("false", position)) {
                position += 5
                return JsonValue.Bool(false)
            }
            throw JsonParseException("Invalid literal at offset $position")
        }

        private fun parseNull(): JsonValue {
            if (text.startsWith("null", position)) {
                position += 4
                return JsonValue.Null
            }
            throw JsonParseException("Invalid literal at offset $position")
        }

        private fun expect(c: Char) {
            if (atEnd() || text[position] != c) {
                throw JsonParseException("Expected '$c' at offset $position")
            }
            position++
        }

        private fun peek(): Char = if (atEnd()) '\u0000' else text[position]
    }
}
