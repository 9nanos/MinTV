package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Channel-number entry in the player: how typed digits build up and when the number is submitted. */
class DirectTuneDigitEntryTest {

    private fun type(digits: String): List<DirectTuneDigitStep> {
        var buffer = ""
        return digits.map { d -> appendDirectTuneDigit(buffer, d).also { buffer = it.buffer } }
    }

    @Test
    fun `first digit is buffered and shown without submitting`() {
        val step = appendDirectTuneDigit("", '7')
        assertEquals("7", step.shown)
        assertEquals("7", step.buffer)
        assertFalse(step.complete)
        assertNull(step.submit)
    }

    @Test
    fun `digits accumulate in order until the limit`() {
        val steps = type("1234")
        assertEquals(listOf("1", "12", "123", "1234"), steps.map { it.shown })
        assertTrue(steps.none { it.complete })
        assertEquals("1234", steps.last().buffer)
    }

    @Test
    fun `fifth digit submits at once and clears the buffer`() {
        val last = type("12345").last()
        assertTrue(last.complete)
        assertEquals(12345, last.submit)
        assertEquals("", last.buffer)
        assertEquals("12345", last.shown) // the OSD still shows what was typed
    }

    @Test
    fun `leading zeros are shown but submit the plain number`() {
        val last = type("00042").last()
        assertEquals("00042", last.shown)
        assertEquals(42, last.submit)
    }

    @Test
    fun `entry after a completed submission starts fresh`() {
        val first = type("99999").last()
        val next = appendDirectTuneDigit(first.buffer, '3')
        assertEquals("3", next.shown)
        assertFalse(next.complete)
    }

    @Test
    fun `limit is exactly five digits`() {
        assertEquals(5, MAX_DIRECT_TUNE_DIGITS)
        val custom = appendDirectTuneDigit("1", '2', maxDigits = 2)
        assertTrue(custom.complete)
        assertEquals(12, custom.submit)
    }
}
