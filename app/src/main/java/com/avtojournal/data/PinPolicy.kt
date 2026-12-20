package com.avtojournal.data

/**
 * Защита PIN от подбора: после 5 неверных попыток — пауза 30 секунд, после 10 и дальше каждые 5 — 5 минут.
 * Счётчик хранится в настройках и не сбрасывается перезапуском приложения; верный PIN обнуляет его.
 */
object PinPolicy {
    const val FREE_TRIES = 5

    /** На сколько заблокировать ввод после [fails]-й неверной попытки подряд (0 — не блокировать). */
    fun lockMs(fails: Int): Long = when {
        fails <= 0 || fails % FREE_TRIES != 0 -> 0L
        fails >= 2 * FREE_TRIES -> 5 * 60_000L
        else -> 30_000L
    }

    /** Сколько попыток осталось до паузы. */
    fun triesLeft(fails: Int): Int = FREE_TRIES - (fails % FREE_TRIES)
}

sealed class PinResult {
    object Ok : PinResult()
    data class Wrong(val triesLeft: Int) : PinResult()
    data class Locked(val untilMs: Long) : PinResult()
}
