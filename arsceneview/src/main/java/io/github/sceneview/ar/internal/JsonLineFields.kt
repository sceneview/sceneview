package io.github.sceneview.ar.internal

/** Minimal field helpers for the two JSON-lines wire formats. */
internal object JsonLineFields {

    /** Writes non-finite values as the JSON number `0`. */
    fun StringBuilder.appendFloat(f: Float) {
        if (!f.isFinite()) append('0') else append(f)
    }

    /** Escapes JSON strings, leaving slashes and non-control Unicode unchanged. */
    fun StringBuilder.appendEscaped(s: String) {
        for (c in s) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c.code < 0x20 -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
        }
    }

    /**
     * [strictUnicode] is false for Rerun's legacy signed hex parsing, which
     * throws on non-hex input; Collaborative rejects malformed escapes with null.
     */
    fun stringField(line: String, name: String, strictUnicode: Boolean = true): String? {
        val key = "\"$name\":\""
        val start = line.indexOf(key).takeIf { it >= 0 } ?: return null
        val from = start + key.length
        val sb = StringBuilder()
        var i = from
        while (i < line.length) {
            val c = line[i]
            if (c == '\\' && i + 1 < line.length) {
                when (val next = line[i + 1]) {
                    '"', '\\', '/' -> sb.append(next)
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (strictUnicode) {
                            sb.append(unicodeEscape(line, i + 2) ?: return null)
                        } else {
                            if (i + 5 >= line.length) return null
                            sb.append(line.substring(i + 2, i + 6).toInt(16).toChar())
                        }
                        i += 4
                    }
                    else -> sb.append(next)
                }
                i += 2
                continue
            }
            if (c == '"') return sb.toString()
            sb.append(c)
            i++
        }
        return null
    }

    private fun unicodeEscape(line: String, from: Int): Char? {
        if (from < 0 || from + 4 > line.length) return null
        var code = 0
        for (k in from until from + 4) {
            val digit = Character.digit(line[k], 16)
            if (digit < 0) return null
            code = code * 16 + digit
        }
        return code.toChar()
    }

    /** Scans an integer prefix; callers retain their Int or Long overflow rules. */
    fun integerToken(line: String, name: String): String? {
        val key = "\"$name\":"
        val start = line.indexOf(key).takeIf { it >= 0 } ?: return null
        var i = start + key.length
        while (i < line.length && line[i].isWhitespace()) i++
        val numStart = i
        if (i < line.length && (line[i] == '-' || line[i] == '+')) i++
        while (i < line.length && line[i].isDigit()) i++
        if (numStart == i) return null
        return line.substring(numStart, i)
    }
}
