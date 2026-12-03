package com.recoverymaster.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupKeyTest {
    @Test
    fun generatedKeysAreValidAndUnique() {
        val a = BackupKey.generate()
        val b = BackupKey.generate()
        assertEquals(32, a.length)
        assertTrue(a.matches(Regex("^[0-9A-Z]{32}$"))) // same check as the security rules
        assertEquals(a, BackupKey.normalize(a))
        assertNotEquals(a, b)
    }

    @Test
    fun typedKeyIsCleanedUp() {
        val key = BackupKey.generate()
        val typed = BackupKey.format(key).lowercase().replace("-", " - ")
        assertEquals(key, BackupKey.normalize(typed))
        assertEquals("0000111100001111000011110000AAAA", BackupKey.normalize("oooo-iiii-0000-llll-oooo-1111-0000-aaaa"))
    }

    @Test
    fun wrongLengthIsRejected() {
        assertNull(BackupKey.normalize("ABCD-EFGH"))
        assertNull(BackupKey.normalize(""))
    }

    @Test
    fun formatGroupsByFour() {
        assertEquals("0123-4567-89AB-CDEF-GHJK-MNPQ-RSTV-WXYZ", BackupKey.format("0123456789ABCDEFGHJKMNPQRSTVWXYZ"))
    }
}
