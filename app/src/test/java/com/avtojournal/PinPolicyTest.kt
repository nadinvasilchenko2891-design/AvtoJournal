package com.avtojournal

import com.avtojournal.data.PinPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class PinPolicyTest {
    @Test fun pauses() {
        assertEquals(0L, PinPolicy.lockMs(1))
        assertEquals(0L, PinPolicy.lockMs(4))
        assertEquals(30_000L, PinPolicy.lockMs(5))
        assertEquals(0L, PinPolicy.lockMs(6))
        assertEquals(300_000L, PinPolicy.lockMs(10))
        assertEquals(300_000L, PinPolicy.lockMs(15))
    }

    @Test fun triesLeft() {
        assertEquals(4, PinPolicy.triesLeft(1))
        assertEquals(1, PinPolicy.triesLeft(4))
        assertEquals(5, PinPolicy.triesLeft(5))
    }
}
