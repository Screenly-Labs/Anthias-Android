package io.screenly.anthias.android.backend.services

import org.junit.Assert.assertEquals
import org.junit.Test

class Pbkdf2Test {
    /** Reference from Python's hashlib.pbkdf2_hmac, which Django uses. */
    @Test
    fun matchesDjango() {
        assertEquals(
            "1Fme3eIDexbx1AwvXgMJi5d01IcW1MyWQu5K27kpiuA=",
            pbkdf2Sha256("Correct-Horse-7", "c2FsdHNhbHQ", 260_000),
        )
    }
}
