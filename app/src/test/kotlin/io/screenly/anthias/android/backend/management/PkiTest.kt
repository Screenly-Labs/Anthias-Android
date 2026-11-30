package io.screenly.anthias.android.backend.management

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PkiTest {
    /** Reference values from Anthias's own `pki.check_code` (Python). */
    @Test
    fun checkCodeMatchesAnthias() {
        assertEquals("FOX7-GC2I-CPQZ", Pki.checkCode("s3cret-Join_value", "A".repeat(64), "b".repeat(64)))
        assertEquals(
            "LTIQ-73SC-BE2C",
            Pki.checkCode("another", "0123456789abcdef".repeat(4), "fedcba9876543210".repeat(4))
        )
    }

    @Test
    fun fingerprintsAreNormalised() {
        val fp = "AB:".repeat(31) + "AB"
        assertEquals("ab".repeat(32), Pki.normalizeFingerprint(fp))
        assertNull(Pki.normalizeFingerprint("not-a-fingerprint"))
    }
}
