package app.n0ull140.localbiliplayer.model

/**
 * 轻量 RFC-8259 JSON 读取器，供纯 Kotlin 解析逻辑共用，避免单元测试依赖 Android `org.json`。
 */
internal class SimpleJsonReader(
    private val input: String,
    private val maxNestingDepth: Int = DEFAULT_MAX_NESTING_DEPTH,
) {
    private var pos = 0
    private var depth = 0

    fun parseDocument(): Any? {
        skipWhitespace()
        val value = readValue()
        skipWhitespace()
        if (pos != input.length) {
            throw IllegalArgumentException("Unexpected trailing content at index $pos")
        }
        return value
    }

    private fun readValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (val ch = input[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't', 'f' -> readBoolean()
            'n' -> readNull()
            '-', in '0'..'9' -> readNumber()
            else -> throw IllegalArgumentException("Unexpected character '$ch' at index $pos")
        }
    }

    private fun readObject(): Map<String, Any?> {
        enterContainer()
        return try {
            readObjectBody()
        } finally {
            depth--
        }
    }

    private fun readObjectBody(): Map<String, Any?> {
        pos++
        skipWhitespace()
        val map = linkedMapOf<String, Any?>()
        if (pos < input.length && input[pos] == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            if (pos >= input.length || input[pos] != '"') {
                throw IllegalArgumentException("Expected string key at index $pos")
            }
            val key = readString()
            skipWhitespace()
            if (pos >= input.length || input[pos] != ':') {
                throw IllegalArgumentException("Expected ':' at index $pos")
            }
            pos++
            map[key] = readValue()
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("Unterminated object")
            when (input[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
            }
        }
    }

    private fun readArray(): List<Any?> {
        enterContainer()
        return try {
            readArrayBody()
        } finally {
            depth--
        }
    }

    private fun readArrayBody(): List<Any?> {
        pos++
        skipWhitespace()
        val list = mutableListOf<Any?>()
        if (pos < input.length && input[pos] == ']') {
            pos++
            return list
        }
        while (true) {
            list += readValue()
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("Unterminated array")
            when (input[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
            }
        }
    }

    private fun enterContainer() {
        if (++depth > maxNestingDepth) {
            throw IllegalArgumentException("JSON nesting depth exceeds $maxNestingDepth")
        }
    }

    private fun readString(): String {
        pos++
        val sb = StringBuilder()
        while (pos < input.length) {
            when (val ch = input[pos++]) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = input[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append(0x08.toChar())
                        'f' -> sb.append(0x0C.toChar())
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > input.length) {
                                throw IllegalArgumentException("Incomplete unicode escape at $pos")
                            }
                            val hex = input.substring(pos, pos + 4)
                            if (!hex.all(::isHexDigit)) {
                                throw IllegalArgumentException("Invalid unicode escape: $hex")
                            }
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape at index $pos")
                    }
                }
                else -> {
                    if (ch.code < 0x20) {
                        throw IllegalArgumentException("Unescaped control character at index $pos")
                    }
                    sb.append(ch)
                }
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun readNumber(): Number {
        val start = pos
        if (input[pos] == '-') pos++
        if (pos >= input.length) throw IllegalArgumentException("Invalid number at $start")
        if (input[pos] == '0') {
            pos++
        } else if (input[pos] in '1'..'9') {
            while (pos < input.length && input[pos] in '0'..'9') pos++
        } else {
            throw IllegalArgumentException("Invalid number at $start")
        }

        var isFloat = false
        if (pos < input.length && input[pos] == '.') {
            isFloat = true
            pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid fraction at $pos")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }

        if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid exponent at $pos")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }

        val raw = input.substring(start, pos)
        if (!isFloat) {
            raw.toLongOrNull()?.let { return it }
        }
        return raw.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number: $raw")
    }

    private fun readBoolean(): Boolean = when {
        input.startsWith("true", pos) -> {
            pos += 4
            true
        }
        input.startsWith("false", pos) -> {
            pos += 5
            false
        }
        else -> throw IllegalArgumentException("Invalid boolean at index $pos")
    }

    private fun readNull(): Any? {
        if (input.startsWith("null", pos)) {
            pos += 4
            return null
        }
        throw IllegalArgumentException("Invalid null at index $pos")
    }

    private fun isHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun skipWhitespace() {
        while (pos < input.length && input[pos] in WHITESPACE) pos++
    }

    private companion object {
        const val DEFAULT_MAX_NESTING_DEPTH = 32
        val WHITESPACE = charArrayOf(' ', '\t', '\r', '\n')
    }
}
