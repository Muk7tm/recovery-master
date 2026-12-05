package com.recoverymaster.app.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactTest {
    @Test fun blanksPhoneNumbersAndEmails() {
        assertEquals("sms to <num> failed", redact("sms to +20 100 123 4567 failed"))
        assertEquals("from <email> ok", redact("from bob.smith+x@gmail.com ok"))
    }

    @Test fun keepsUsefulErrorDetails() {
        val s = "write sms failed (400): code 22P05 at Cloud.kt:123"
        assertEquals(s, redact(s))
    }

    @Test fun removesTheRowADatabaseErrorQuotes() {
        val out = redact("""{"details":"Failing row contains (dev, 1, Mom, hello my secret text)."}""")
        assertFalse(out.contains("secret"))
        assertTrue(out.contains("Failing row contains <removed>"))
    }

    @Test fun stackShowsClassFramesAndCauses() {
        val s = stackOf(IllegalStateException("call +201001234567", RuntimeException("inner")))
        assertTrue(s.startsWith("java.lang.IllegalStateException: call <num>"))
        assertTrue(s.contains("Caused by: java.lang.RuntimeException: inner"))
        assertTrue(s.contains("  at "))
    }
}
