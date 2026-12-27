package tv.own.owntv.features.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The PIN box typed from the remote's number keys. */
class PinEntryTest {
    @Test fun fourDigitsAreEnoughToEnter() {
        var pin = ""
        "123".forEach { pin = pinWithDigit(pin, it) }
        assertFalse(pinReady(pin))
        pin = pinWithDigit(pin, '4')
        assertTrue(pinReady(pin))
    }

    @Test fun typingStopsAtTheLongestPin() {
        var pin = ""
        "12345678".forEach { pin = pinWithDigit(pin, it) }
        assertEquals("123456", pin)
    }
}
