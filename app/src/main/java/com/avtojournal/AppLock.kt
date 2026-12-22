package com.avtojournal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Замок (PIN) — один на всё приложение. Живёт столько же, сколько процесс: если Android выгрузил приложение
 * из памяти, новый процесс начинается запертым (раньше экран восстанавливался открытым, без PIN).
 * Показывает его отдельный экран [com.avtojournal.ui.lock.LockActivity]: он закрывает и открытые окна.
 */
class AppLock(private val pinOn: () -> Boolean, private val now: () -> Long) {
    private var unlocked = false
    private var leftAt = 0L
    private val _locked = MutableStateFlow(pinOn())
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** Экран создан. [fresh] — открыт заново, а не восстановлен (поворот, возврат): сразу просим PIN. */
    fun onCreate(fresh: Boolean) {
        if (fresh || !pinOn()) unlocked = !pinOn()
        publish()
    }

    /** Приложение на экране: заперто, если его не было дольше [LIMIT_MS]. */
    fun onStart() {
        if (pinOn() && unlocked && leftAt > 0 && now() - leftAt > LIMIT_MS) unlocked = false
        leftAt = 0L
        publish()
    }

    fun onStop() {
        if (unlocked) leftAt = now()
    }

    fun unlock() {
        unlocked = true
        leftAt = 0L
        publish()
    }

    private fun publish() { _locked.value = pinOn() && !unlocked }

    companion object { const val LIMIT_MS = 30_000L }
}
