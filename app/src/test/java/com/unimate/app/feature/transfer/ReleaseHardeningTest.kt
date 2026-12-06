package com.unimate.app.feature.transfer

import com.unimate.app.feature.security.failedPinDelay
import com.unimate.app.feature.security.pinDelayAfterRestart
import org.junit.Assert.*
import org.junit.Test

class ReleaseHardeningTest {
    @Test fun nestingValidationIgnoresEscapedQuotedData() {
        requireBoundedJson("""{"notes":"{[}] \"quoted\" / #","rows":[{}]}""")
        assertThrows(IllegalArgumentException::class.java) { requireBoundedJson("[".repeat(40) + "]".repeat(40)) }
        assertThrows(IllegalArgumentException::class.java) { requireBoundedJson("""{"rows":[}""") }
        assertThrows(IllegalStateException::class.java) { requireBoundedJson("""{"rows": /* comment */ []}""") }
    }

    @Test fun pinCooldownUsesMonotonicTimeAndRebasesAfterReboot() {
        assertEquals(0, failedPinDelay(4))
        assertEquals(30_000, failedPinDelay(5))
        assertEquals(960_000, failedPinDelay(100))
        assertEquals(25_000, pinDelayAfterRestart(12, 12, 30_000, 35_000, 10_000))
        assertEquals(0, pinDelayAfterRestart(12, 12, 30_000, 35_000, 35_001))
        assertEquals(30_000, pinDelayAfterRestart(12, 13, 30_000, 35_000, 100))
    }
}
