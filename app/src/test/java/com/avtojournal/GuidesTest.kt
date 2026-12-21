package com.avtojournal

import com.avtojournal.ui.tour.stepsWord
import org.junit.Assert.assertEquals
import org.junit.Test

class GuidesTest {
    @Test
    fun stepsWord_plural() {
        assertEquals("1 шаг", stepsWord(1))
        assertEquals("4 шага", stepsWord(4))
        assertEquals("6 шагов", stepsWord(6))
        assertEquals("11 шагов", stepsWord(11))
        assertEquals("22 шага", stepsWord(22))
    }
}
