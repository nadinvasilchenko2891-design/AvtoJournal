package com.avtojournal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private var pin = true
    private var time = 1_000L
    private fun lock() = AppLock({ pin }, { time })

    @Test
    fun newProcess_isLocked_evenIfScreenRestored() {
        // Android выгрузил приложение и восстановил экран — всё равно просим PIN
        val l = lock(); l.onCreate(fresh = false); l.onStart()
        assertTrue(l.locked.value)
        l.unlock(); assertFalse(l.locked.value)
    }

    @Test
    fun locksOnlyAfter30Seconds() {
        val l = lock(); l.onCreate(true); l.onStart(); l.unlock()
        l.onStop(); time += 29_000; l.onStart()
        assertFalse(l.locked.value)
        l.onStop(); time += 31_000; l.onStart()
        assertTrue(l.locked.value)
        // долго вводил PIN — после ввода снова не запирается
        l.onStop(); time += 60_000; l.unlock(); l.onStart()
        assertFalse(l.locked.value)
    }

    @Test
    fun rotationKeepsOpen_newOpeningLocks() {
        val l = lock(); l.onCreate(true); l.onStart(); l.unlock()
        l.onStop(); l.onCreate(fresh = false); l.onStart()
        assertFalse(l.locked.value)
        l.onCreate(fresh = true)
        assertTrue(l.locked.value)
    }

    @Test
    fun withoutPin_neverLocks_andTurningOnDoesNotLockAtOnce() {
        pin = false
        val l = lock(); l.onCreate(true); l.onStart()
        l.onStop(); time += 100_000; l.onStart()
        assertFalse(l.locked.value)
        pin = true // включили PIN в настройках
        assertFalse(l.locked.value)
        l.onStop(); time += 31_000; l.onStart()
        assertTrue(l.locked.value)
    }
}
