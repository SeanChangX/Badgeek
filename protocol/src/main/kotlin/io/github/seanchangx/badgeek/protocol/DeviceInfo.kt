package io.github.seanchangx.badgeek.protocol

/**
 * Status the badge pushes on `bb02` about once a second while connected
 * (`A0 | 0D | 00 | LEN | JSON | A1`). Space is in KB; [storedItems] is the number of stored pictures.
 */
data class DeviceInfo(
    val name: String,
    val storedItems: Long?,
    val totalSpaceKb: Long?,
    val freeSpaceKb: Long?,
    val brand: Long?,
    val raw: String,
) {
    /** A badge reports an empty name until it has been given one. */
    val needsName: Boolean get() = name.isEmpty()
}

sealed interface DeviceInfoResult {
    data class Parsed(val info: DeviceInfo) : DeviceInfoResult

    /** A notification that is not a device-info message (byte 1 is not 0x0D). */
    data class Other(val type: Int) : DeviceInfoResult

    data class Malformed(val reason: String) : DeviceInfoResult
}

object DeviceInfoParser {
    private const val TYPE_OFFSET = 1
    private const val PAYLOAD_OFFSET = 5

    fun parse(value: ByteArray): DeviceInfoResult {
        if (value.size < PAYLOAD_OFFSET) return DeviceInfoResult.Malformed("notification shorter than 5 bytes")
        val type = value[TYPE_OFFSET].toInt() and 0xFF
        if (type != BadgeCommand.Settings.code) return DeviceInfoResult.Other(type)
        val text = value.copyOfRange(PAYLOAD_OFFSET, value.size).decodeToString()
        val end = text.lastIndexOf('}')
        val start = text.indexOf('{')
        if (start < 0 || end < start) return DeviceInfoResult.Malformed("no JSON object in payload")
        val json = text.substring(start, end + 1)
        val fields = FlatJson.parseObject(json) ?: return DeviceInfoResult.Malformed("payload is not a flat JSON object")
        return DeviceInfoResult.Parsed(
            DeviceInfo(
                name = (fields["devname"] as? String).orEmpty(),
                storedItems = fields["size"] as? Long,
                totalSpaceKb = fields["allspace"] as? Long,
                freeSpaceKb = fields["freespace"] as? Long,
                brand = fields["brand"] as? Long,
                raw = json,
            ),
        )
    }
}

/**
 * Minimal parser for one flat JSON object whose values are strings, integers, booleans or null.
 * The badge only sends such objects; anything else is rejected rather than guessed.
 */
internal object FlatJson {
    fun parseObject(text: String): Map<String, Any?>? = runCatching { Reader(text).readObject() }.getOrNull()

    private class Reader(private val s: String) {
        private var i = 0

        fun readObject(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            expect('{')
            skipWs()
            if (peek() == '}') { i++; return finish(out) }
            while (true) {
                skipWs()
                val key = readString()
                skipWs(); expect(':'); skipWs()
                out[key] = readValue()
                skipWs()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return finish(out)
                    else -> error("expected , or }")
                }
            }
        }

        private fun finish(out: Map<String, Any?>): Map<String, Any?> {
            skipWs()
            check(i == s.length) { "trailing data" }
            return out
        }

        private fun readValue(): Any? = when (val c = peek()) {
            '"' -> readString()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> if (c == '-' || c.isDigit()) readNumber() else error("unsupported value")
        }

        private fun readNumber(): Long {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            check(i < s.length && s[i] !in ".eE" || i == s.length) { "only integers are supported" }
            return s.substring(start, i).toLong()
        }

        private fun literal(word: String, value: Any?): Any? {
            check(s.startsWith(word, i)) { "bad literal" }
            i += word.length
            return value
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                when (val c = s[i++]) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun peek(): Char = s[i]
        private fun expect(c: Char) { check(s[i++] == c) { "expected $c" } }
        private fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }
    }
}
