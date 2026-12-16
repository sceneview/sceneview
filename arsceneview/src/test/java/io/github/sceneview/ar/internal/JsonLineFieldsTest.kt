package io.github.sceneview.ar.internal

import io.github.sceneview.ar.collaborative.CollaborativeMessage
import io.github.sceneview.ar.collaborative.CollaborativeWireFormat
import io.github.sceneview.ar.internal.JsonLineFields.appendEscaped
import io.github.sceneview.ar.internal.JsonLineFields.appendFloat
import io.github.sceneview.ar.internal.JsonLineFields.integerToken
import io.github.sceneview.ar.internal.JsonLineFields.stringField
import io.github.sceneview.ar.rerun.RerunWireFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonLineFieldsTest {

    @Test
    fun `escaper preserves both formats output for every control character`() {
        val expected = listOf(
            "\\u0000", "\\u0001", "\\u0002", "\\u0003", "\\u0004", "\\u0005", "\\u0006", "\\u0007",
            "\\u0008", "\\t", "\\n", "\\u000b", "\\u000c", "\\r", "\\u000e", "\\u000f",
            "\\u0010", "\\u0011", "\\u0012", "\\u0013", "\\u0014", "\\u0015", "\\u0016", "\\u0017",
            "\\u0018", "\\u0019", "\\u001a", "\\u001b", "\\u001c", "\\u001d", "\\u001e", "\\u001f",
        )
        for (code in expected.indices) {
            assertEquals(expected[code], buildString { appendEscaped(code.toChar().toString()) })
        }
        assertEquals("\\\"\\\\/Aé😀", buildString { appendEscaped("\"\\/Aé😀") })
    }

    @Test
    fun `float writer clamps non-finite values and preserves finite spelling`() {
        for (value in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals("0", buildString { appendFloat(value) })
        }
        for (value in listOf(0f, -0.0f, -1.5f, 1.7f, 1e-20f, Float.MAX_VALUE)) {
            assertEquals(value.toString(), buildString { appendFloat(value) })
        }
    }

    @Test
    fun `both string modes decode escapes and retain unknown escape handling`() {
        for (strict in listOf(true, false)) {
            assertEquals("\"\\/\n\r\tbfq", stringField(
                """{"s":"\"\\\/\n\r\t\b\f\q"}""", "s", strict,
            ))
            assertEquals("Aéé😀", stringField(
                """{"s":"\u0041\u00e9\u00E9\uD83D\uDE00"}""", "s", strict,
            ))
            assertEquals("", stringField("""{"s":""}""", "s", strict))
            assertEquals("first", stringField("""{"s":"first","s":"second"}""", "s", strict))
            assertEquals("raw\ntext", stringField("{\"s\":\"raw\ntext\"}", "s", strict))
        }
    }

    @Test
    fun `both string modes require an exact key and closing quote`() {
        for (strict in listOf(true, false)) {
            for (line in listOf("", "{}", "not json", """{"s":null}""",
                """{"s": "text"}""", """{"s" :"text"}""", "\"s\":\"unterminated\\")) {
                assertNull(line, stringField(line, "s", strict))
            }
            // These deliberately have no closing quote, even after four valid digits.
            for (tail in listOf("\\u", "\\u0", "\\u00", "\\u004", "\\u0041")) {
                assertNull(tail, stringField("\"s\":\"$tail", "s", strict))
            }
        }
    }

    @Test
    fun `Collaborative rejects malformed and signed unicode escapes`() {
        for (escape in listOf("ZZZZ", "12G4", "-123", "+123", "00\"}")) {
            assertNull(escape, stringField("\"s\":\"\\u$escape\"", "s"))
        }
    }

    @Test
    fun `Rerun retains signed unicode conversion and non-hex exceptions`() {
        assertEquals(0x123.toChar().toString(), stringField("""{"s":"\u+123"}""", "s", false))
        assertEquals((-0x123).toChar().toString(), stringField("""{"s":"\u-123"}""", "s", false))
        for (escape in listOf("ZZZZ", "12G4", "00\"}")) {
            try {
                stringField("\"s\":\"\\u$escape\"", "s", false)
                throw AssertionError("expected NumberFormatException for $escape")
            } catch (_: NumberFormatException) {
                // This is the legacy Rerun behavior, including a truncated escape with a quote.
            }
        }
    }

    @Test
    fun `integer scanner retains signs whitespace and prefix-only parsing`() {
        for ((body, expected) in listOf(
            "-123" to "-123", "+42" to "+42", " \t\r\n-7" to "-7",
            "1e40" to "1", "-1.5" to "-1", "12garbage" to "12",
            "+" to "+", "-" to "-", "١٢" to "١٢",
        )) {
            assertEquals(expected, integerToken("{\"n\":$body}", "n"))
        }
        assertEquals("1", integerToken("""{"n":1,"n":2}""", "n"))
        for (line in listOf("", "{}", "not json", """{"n" :1}""", """{"n":"1"}""",
            """{"n":NaN}""", """{"n":Infinity}""", """{"n":null}""", "\"n\":  ")) {
            assertNull(line, integerToken(line, "n"))
        }
    }

    @Test
    fun `integer conversions retain independent Int and Long overflow limits`() {
        for (value in listOf(Int.MIN_VALUE, -1, 0, Int.MAX_VALUE)) {
            val token = integerToken("{\"n\":$value}", "n")!!
            assertEquals(value, token.toIntOrNull())
            assertEquals(value.toLong(), token.toLongOrNull())
        }
        for (value in listOf(Long.MIN_VALUE, -2147483649L, 2147483648L, Long.MAX_VALUE)) {
            val token = integerToken("{\"n\":$value}", "n")!!
            assertNull(token.toIntOrNull())
            assertEquals(value, token.toLongOrNull())
        }
        for (body in listOf("9223372036854775808", "-9223372036854775809", "+", "-")) {
            val token = integerToken("{\"n\":$body}", "n")!!
            assertNull(token.toIntOrNull())
            assertNull(token.toLongOrNull())
        }
    }

    @Test
    fun `formats select their original Unicode modes`() {
        assertNull(CollaborativeWireFormat.parse("""{"type":"hello","peer":"\u+123"}"""))
        val ack = RerunWireFormat.parseControlAck(
            """{"type":"control","ack":"saved","path":"\u+123","events":2147483648}""",
        )!!
        assertEquals(0x123.toChar().toString(), ack.path)
        assertEquals(0, ack.events)
        val pose = CollaborativeWireFormat.parse(
            """{"type":"pose","peer":"p","t":2147483648,"translation":[-1,2e-3,0],"quaternion":[0,0,0,1]}""",
        ) as CollaborativeMessage.ParticipantPose
        assertEquals(2147483648L, pose.epochMs)
        assertTrue(pose.translation.contentEquals(floatArrayOf(-1f, 2e-3f, 0f)))
    }
}
